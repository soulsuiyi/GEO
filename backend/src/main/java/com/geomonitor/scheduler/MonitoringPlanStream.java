package com.geomonitor.scheduler;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import io.lettuce.core.Consumer;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.RedisURI;
import io.lettuce.core.ScriptOutputType;
import io.lettuce.core.StreamMessage;
import io.lettuce.core.XAutoClaimArgs;
import io.lettuce.core.XGroupCreateArgs;
import io.lettuce.core.XReadArgs;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;

import com.geomonitor.monitoring.repository.projection.DueMonitoringPlanRow;
import com.geomonitor.monitoring.service.MonitoringService;

/** 传递到期计划标识，实际归属、轮次及执行状态由 MySQL 复核。 */
@Component
@Profile("mysql")
@ConditionalOnProperty(name = "geo.redis-streams.enabled", havingValue = "true")
public class MonitoringPlanStream {
    private static final Logger LOG = LoggerFactory.getLogger(MonitoringPlanStream.class);
    private static final String GROUP = "monitoring-plans";
    // 限制同一轮次的重复派发。标记会过期，Redis 丢失消息后 MySQL 仍可重新派发。
    private static final String PUBLISH = """
            if redis.call('EXISTS', KEYS[2]) == 1 then return 0 end
            redis.call('XADD', KEYS[1], '*', 'enterprise', ARGV[1], 'brand', ARGV[2],
                       'plan', ARGV[3], 'dueAt', ARGV[4])
            redis.call('SET', KEYS[2], '1', 'EX', '300')
            return 1
            """;
    // 消费组是该应用的唯一订阅方，确认和删除同一条消息一次完成。
    private static final String COMPLETE = """
            if redis.call('XACK', KEYS[1], ARGV[1], ARGV[2]) == 1 then
                return redis.call('XDEL', KEYS[1], ARGV[2])
            end
            return 0
            """;
    private final MonitoringService monitoring;
    private final RedisClient client;
    private final String stream;
    private final long reclaimIdleMs;
    private final Consumer<String> consumer = Consumer.from(GROUP, UUID.randomUUID().toString());
    private StatefulRedisConnection<String, String> connection;
    private boolean groupReady;
    private String reclaimCursor = "0-0";

    public MonitoringPlanStream(MonitoringService monitoring,
                                @Value("${geo.redis-streams.url}") String url,
                                @Value("${geo.redis-streams.key}") String stream,
                                @Value("${geo.redis-streams.reclaim-idle-ms}") long reclaimIdleMs) {
        if (stream.isBlank() || reclaimIdleMs <= 0) {
            throw new IllegalArgumentException("Redis Stream key and reclaim idle duration must be valid");
        }
        this.monitoring = monitoring;
        var uri = RedisURI.create(url);
        uri.setTimeout(Duration.ofSeconds(3));
        this.client = RedisClient.create(uri);
        this.stream = stream;
        this.reclaimIdleMs = reclaimIdleMs;
    }

    private static final String TASK_GROUP = "api-workers";
    private final Consumer<String> taskConsumer = Consumer.from(TASK_GROUP, UUID.randomUUID().toString());
    private boolean taskGroupReady;
    private String taskCursor = "0-0";

    /** 单独的流和消费组只传任务主键，不传品牌数据、题目或凭据。 */
    public synchronized void publishTasks(List<Long> ids) {
        var redis = commands();
        for (long id : ids) redis.xadd(stream + ":api", Map.of("task", Long.toString(id)));
    }

    public synchronized List<StreamMessage<String,String>> readTasks(int limit) {
        String key = stream + ":api";
        var redis = commands();
        try {
            if (!taskGroupReady) {
                try {
                    redis.xgroupCreate(XReadArgs.StreamOffset.from(key, "0-0"), TASK_GROUP, XGroupCreateArgs.Builder.mkstream());
                } catch (RedisCommandExecutionException failure) {
                    if (!failure.getMessage().startsWith("BUSYGROUP")) throw failure;
                }
                taskGroupReady = true;
            }
            var pending = redis.xautoclaim(key, XAutoClaimArgs.Builder.xautoclaim(taskConsumer, reclaimIdleMs, taskCursor).count(limit));
            taskCursor = pending.getId();
            if (!pending.getMessages().isEmpty()) return pending.getMessages();
            return redis.xreadgroup(taskConsumer, XReadArgs.Builder.count(limit), XReadArgs.StreamOffset.lastConsumed(key));
        } catch (RuntimeException failure) {
            taskGroupReady = false;
            taskCursor = "0-0";
            throw failure;
        }
    }

    public synchronized void confirmTask(String id) {
        commands().eval(COMPLETE, ScriptOutputType.INTEGER, new String[]{stream + ":api"}, TASK_GROUP, id);
    }

    public synchronized void dispatch(List<DueMonitoringPlanRow> plans) {
        if (plans.isEmpty()) {
            return;
        }
        try {
            var redis = commands();
            for (var plan : plans) {
                String marker = stream + ":sent:" + plan.enterpriseId() + ":" + plan.brandId()
                        + ":" + plan.id() + ":" + plan.nextRunAt();
                redis.eval(PUBLISH, ScriptOutputType.INTEGER, new String[]{stream, marker},
                        Long.toString(plan.enterpriseId()), Long.toString(plan.brandId()),
                        Long.toString(plan.id()), plan.nextRunAt().toString());
            }
        } catch (RuntimeException failure) {
            groupReady = false;
            throw failure;
        }
    }

    public synchronized void consume() {
        try {
            var redis = commands();
            var reclaimed = redis.xautoclaim(stream, XAutoClaimArgs.Builder.xautoclaim(
                    consumer, reclaimIdleMs, reclaimCursor).count(1));
            reclaimCursor = reclaimed.getId();
            for (var message : reclaimed.getMessages()) {
                execute(redis, message);
            }
            for (var message : redis.xreadgroup(consumer, XReadArgs.Builder.count(1),
                    XReadArgs.StreamOffset.lastConsumed(stream))) {
                execute(redis, message);
            }
        } catch (RuntimeException failure) {
            // Redis 重启丢失组时，下一轮重新初始化；派发来源仍是 MySQL。
            groupReady = false;
            reclaimCursor = "0-0";
            throw failure;
        }
    }

    private RedisCommands<String, String> commands() {
        if (connection == null || !connection.isOpen()) {
            connection = client.connect();
            groupReady = false;
        }
        var redis = connection.sync();
        if (!groupReady) {
            try {
                redis.xgroupCreate(XReadArgs.StreamOffset.from(stream, "0-0"), GROUP,
                        XGroupCreateArgs.Builder.mkstream());
            } catch (RedisCommandExecutionException failure) {
                if (!failure.getMessage().startsWith("BUSYGROUP")) {
                    throw failure;
                }
            }
            groupReady = true;
        }
        return redis;
    }

    private void execute(RedisCommands<String, String> redis, StreamMessage<String, String> message) {
        Map<String, String> fields = message.getBody();
        long enterprise;
        long brand;
        long plan;
        LocalDateTime dueAt;
        try {
            enterprise = Long.parseLong(fields.get("enterprise"));
            brand = Long.parseLong(fields.get("brand"));
            plan = Long.parseLong(fields.get("plan"));
            dueAt = LocalDateTime.parse(fields.getOrDefault("dueAt", ""));
        } catch (NumberFormatException | DateTimeParseException invalid) {
            LOG.warn("Discarding malformed monitoring stream message {}", message.getId());
            complete(redis, message.getId());
            return;
        }
        try {
            monitoring.runQueuedPlan(enterprise, brand, plan, dueAt);
        } catch (RuntimeException failure) {
            // 留在待确认列表，由空闲超时后的领取重试。日志不输出消息正文或连接凭据。
            LOG.warn("Monitoring stream message {} remains pending ({})",
                    message.getId(), failure.getClass().getSimpleName());
            return;
        }
        complete(redis, message.getId());
    }

    private void complete(RedisCommands<String, String> redis, String id) {
        redis.eval(COMPLETE, ScriptOutputType.INTEGER, new String[]{stream}, GROUP, id);
    }

    @PreDestroy
    public synchronized void close() {
        if (connection != null) {
            connection.close();
        }
        client.shutdown();
    }
}
