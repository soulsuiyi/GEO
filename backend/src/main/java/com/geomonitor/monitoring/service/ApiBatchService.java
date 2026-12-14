package com.geomonitor.monitoring.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.collection.api.PlatformClient;
import com.geomonitor.collection.strategy.ApiCollectionStrategy;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.monitoring.dto.RunResponse;
import com.geomonitor.monitoring.repository.ApiTaskRepository;
import com.geomonitor.report.repository.AutoReviewRepository;
import com.geomonitor.monitoring.repository.MonitoringRepository;
import com.geomonitor.monitoring.repository.projection.ApiBatchProgress;
import com.geomonitor.monitoring.repository.projection.ApiChannelCount;
import com.geomonitor.monitoring.repository.projection.ApiTaskRow;
import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;
import com.geomonitor.monitoring.repository.projection.MonitoringFactRow;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

/** API 任务的领取、重试与汇总。所有外部请求都在短事务之外执行。 */
@Service
@Profile("mysql")
public class ApiBatchService {
    private final ApiTaskRepository tasks;
    private final MonitoringRepository monitoring;
    private final AutoReviewRepository reviews;
    private final ApiCollectionStrategy api;
    private final BrandAccessService brands;
    private final TenantRepository tenants;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;
    private final Environment environment;
    private final int concurrency;
    private final int intervalMs;

    public ApiBatchService(AutoReviewRepository reviews, ApiTaskRepository tasks, MonitoringRepository monitoring, ApiCollectionStrategy api,
                           BrandAccessService brands, TenantRepository tenants, ObjectMapper json,
                           PlatformTransactionManager manager, Environment environment,
                           @Value("${GEO_API_PLATFORM_CONCURRENCY:2}") int concurrency,
                           @Value("${GEO_API_PLATFORM_INTERVAL_MS:500}") int intervalMs) {
        this.environment = environment;
        this.reviews = reviews;
        this.tasks = tasks;
        this.monitoring = monitoring;
        this.api = api;
        this.brands = brands;
        this.tenants = tenants;
        this.json = json;
        this.transaction = new TransactionTemplate(manager);
        // 等待品牌锁或平台锁后必须读取最新状态，避免重复领取及跨实例超发。
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        if (concurrency < 1 || concurrency > 32 || intervalMs < 0 || intervalMs > 60000) {
            throw new IllegalArgumentException("Invalid API platform limits");
        }
        this.concurrency = concurrency;
        this.intervalMs = intervalMs;
    }

    /** 调用者已锁定品牌。相同诊断在运行中复用批次，终态后允许再次检测。 */
    RunResponse enqueue(long enterprise, long brand, long actor, Long plan, String trigger,
                        List<MonitoringQuestionRow> questions, List<MonitoringChannelRow> channels,
                        LocalDateTime start, String coverage) {
        String fingerprint = plan == null ? digest(List.of(questions, coverage)) : null;
        if (fingerprint != null) {
            var existing = tasks.active(enterprise, brand, fingerprint);
            if (existing.isPresent()) return new RunResponse(existing.get(), null);
        }
        long batch = monitoring.insertBatch(enterprise, brand, plan, trigger, start, coverage);
        tasks.initialize(batch, actor, fingerprint);
        for (var question : questions) {
            var facts = monitoring.activeFacts(enterprise, brand, question.id());
            for (var channel : channels) {
                var input = new Input(question.questionText(), question.category(), question, facts, channel);
                tasks.add(enterprise, brand, batch, question.id(), channel.id(), channel.adapterCode(), write(input));
            }
        }
        return new RunResponse(batch, null);
    }

    public List<ApiBatchProgress> progress(Viewer actor, long brand, boolean plans, Long batch) {
        brands.requireBrand(actor, brand);
        var rows = tasks.progress(actor.enterpriseId(), brand, plans, batch);
        if (batch != null && rows.isEmpty()) throw BusinessErrors.notFound();
        return rows;
    }

    @Transactional
    public void change(Viewer actor, long brand, long batch, String action) {
        brands.requireEditor(actor);
        brands.lockWritableBrand(actor, brand);
        long enterprise = actor.enterpriseId();
        String state = tasks.lock(enterprise, brand, batch).orElseThrow(BusinessErrors::notFound);
        boolean active = "RUNNING".equals(state) || "PENDING".equals(state);
        if ("PAUSE".equals(action) && active) tasks.pause(batch, true);
        else if ("RESUME".equals(action) && "PAUSED".equals(state)) tasks.pause(batch, false);
        else if ("CANCEL".equals(action) && (active || "PAUSED".equals(state))) tasks.cancel(batch);
        else throw BusinessErrors.conflict("该批次状态已变化，请刷新后重试");
        tenants.audit(enterprise, brand, actor.userId(), action, "API_BATCH", batch, UUID.randomUUID().toString());
    }

    public boolean enabled() {
        return api.enabled();
    }

    public void execute(long id) {
        if (!enabled()) return;
        var lease = transaction.execute(status -> claim(id));
        if (lease == null) return;
        long started = System.nanoTime();
        var input = lease.input();
        PlatformClient.Response response;
        try {
            response = api.request(input.channel(), input.question(), lease.task().apiTimeoutMs());
        } catch (RuntimeException unexpected) {
            response = PlatformClient.Response.failed("API_RESPONSE_ERROR");
        }
        long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        var result = response;
        transaction.executeWithoutResult(status -> complete(lease, result, duration));
    }

    private Lease claim(long id) {
        var hint = tasks.candidate(id).orElse(null);
        if (hint == null || !monitoring.lockActiveBrand(hint.enterpriseId(), hint.brandId())) return null;
        tasks.lock(hint.enterpriseId(), hint.brandId(), hint.batchId()).orElseThrow();
        var task = tasks.candidate(id).orElse(null);
        if (task == null || (task.planId() != null &&
                !monitoring.isPlanActive(task.enterpriseId(), task.brandId(), task.planId()))) return null;
        if (task.expired()) {
            tasks.finish(id, "LEASE_EXPIRED", api.retryable("LEASE_EXPIRED", task.attempts(), task.apiRetries()) ? 500L : null, null);
            summarize(task);
            return null;
        }
        Input input = read(task.queryParams(), Input.class);
        if (input.channel().platformId() != task.platformId() || !api.supports(input.channel()) || !monitoring.isApiChannelCurrent(input.channel().id(), input.channel().adapterCode())) {
            tasks.finish(id, "API_CHANNEL_DISABLED", null, null);
            summarize(task);
            return null;
        }
        // 企业共享平台额度，平台编码来自服务端渠道快照。可分别覆盖通用限额。
        String prefix = "GEO_API_" + input.channel().platformCode();
        int cap = task.apiConcurrency() != null ? task.apiConcurrency() : limit(prefix + "_CONCURRENCY", concurrency);
        int spacing = task.apiIntervalMs() != null ? task.apiIntervalMs() : limit(prefix + "_INTERVAL_MS", intervalMs);
        if (cap < 1 || cap > 32 || spacing < 0 || spacing > 60000) {
            tasks.finish(id, "API_CONFIGURATION_INVALID", null, null);
            summarize(task);
            return null;
        }
        if (!tasks.reserve(task.platformId(), cap, spacing)) {
            tasks.defer(id);
            return null;
        }
        String token = UUID.randomUUID().toString();
        tasks.start(task, token);
        return new Lease(task, input, token);
    }

    private void complete(Lease lease, PlatformClient.Response response, long duration) {
        var task = lease.task();
        var input = lease.input();
        if (!monitoring.lockActiveBrand(task.enterpriseId(), task.brandId())) return;
        var state = tasks.lock(task.enterpriseId(), task.brandId(), task.batchId()).orElseThrow();
        // 暂停只拦截新领取。取消或过期后，旧进程不得再写入结果。
        if (!Set.of("RUNNING","PAUSED").contains(state) || !tasks.owns(task.id(), lease.token())) return;
        String failure = monitoring.isApiChannelCurrent(input.channel().id(), input.channel().adapterCode())
                ? response.failure() : "API_CHANNEL_DISABLED";
        if ("API_HTTP_429".equals(failure) && response.retryAfterSeconds() != null) {
            tasks.cooldown(task.platformId(), Math.min(86400, response.retryAfterSeconds()));
        }
        Long delay = null;
        if (api.retryable(failure, task.attempts()+1, task.apiRetries())) {
            long backoff = 250L << task.attempts();
            Long seconds = response.retryAfterSeconds();
            if (seconds == null) delay = backoff;
            else if (seconds >= 0 && seconds <= 86400) delay = Math.max(backoff, seconds * 1000L);
        }
        tasks.finish(task.id(), failure, delay, duration);
        if (failure == null) {
            long result = monitoring.insertApiResult(task.enterpriseId(), task.brandId(), task.id(), input.snapshot(),
                    write(input.facts()), write(Map.of("simulated",false,"channelId",input.channel().id())),
                    response.answer(), response.model(), now());
            int sequence = 1;
            for (var citation : response.citations()) {
                monitoring.insertCitation(result, sequence++, citation.url(), citation.snippet(), citation.origin());
            }
        }
        summarize(task);
    }

    /** 批次行锁与报告批次唯一键共同保证最后一题只触发一次报告。 */
    private void summarize(ApiTaskRow task) {
        if (tasks.unfinished(task.batchId())) return;
        var counts = tasks.counts(task.batchId());
        int success = counts.stream().mapToInt(ApiChannelCount::succeeded).sum();
        int total = counts.stream().mapToInt(ApiChannelCount::total).sum();
        var channels = read(task.platformSnapshot(), Coverage.class).channels();
        var summary = channels.stream().map(channel -> {
            var row = counts.stream().filter(c -> c.channelId() == channel.id()).findFirst().orElseThrow();
            return api.summary(channel, row.total(), row.succeeded());
        }).toList();
        var end = now();
        tasks.terminal(task.batchId(), success == 0 ? "FAILED" : success == total ? "SUCCEEDED" : "PARTIAL", end);
        long report = monitoring.insertReport(task.enterpriseId(), task.brandId(), task.actor(), task.batchId(), task.windowStart(),
                end, api.ruleVersion(), task.platformSnapshot(), write(summary));
        // 同事务登记异步任务，提交后工作线程才可见；这里不调用模型。
        if (success > 0) reviews.enqueue(task.enterpriseId(),task.brandId(),report);
    }

    private int limit(String key, int defaultValue) {
        try {
            return Integer.parseInt(environment.getProperty(key, Integer.toString(defaultValue)));
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(BusinessTime.OFFSET);
    }

    private String digest(Object value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(value)));
        } catch (NoSuchAlgorithmException | JsonProcessingException e) {
            throw new IllegalStateException("无法生成诊断指纹", e);
        }
    }

    private String write(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("无法保存采集快照", e); }
    }

    private <T> T read(String value, Class<T> type) {
        try { return json.readValue(value, type); }
        catch (JsonProcessingException e) { throw new IllegalStateException("无法读取采集快照", e); }
    }

    /** 保留原失败明细读取的 question、category 路径，重试始终使用建单时的事实。 */
    private record Input(String question, String category, MonitoringQuestionRow snapshot,
                         List<MonitoringFactRow> facts, MonitoringChannelRow channel) {}
    /** 仅解析汇总所需的渠道，其他字段仍原样进入报告。 */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    private record Coverage(List<MonitoringChannelRow> channels) {}
    /** 令牌只在服务端工作线程内传递。 */
    private record Lease(ApiTaskRow task, Input input, String token) {}
}
