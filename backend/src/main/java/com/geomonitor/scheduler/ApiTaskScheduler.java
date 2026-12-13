package com.geomonitor.scheduler;

import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.geomonitor.monitoring.repository.ApiTaskRepository;
import com.geomonitor.monitoring.service.ApiBatchService;

/** 按空闲线程数量拆批派发，禁用 Streams 时仍由同一套 MySQL 租约控制执行。 */
@Component
@Profile("mysql")
public class ApiTaskScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiTaskScheduler.class);
    private final ApiBatchService batches;
    private final ApiTaskRepository tasks;
    private final Optional<MonitoringPlanStream> stream;
    private final ExecutorService workers;
    private final Semaphore slots;

    public ApiTaskScheduler(ApiBatchService batches, ApiTaskRepository tasks, Optional<MonitoringPlanStream> stream,
                            @Value("${GEO_API_WORKERS:4}") int count) {
        if (count < 1 || count > 32) throw new IllegalArgumentException("GEO_API_WORKERS must be 1..32");
        this.batches = batches;
        this.tasks = tasks;
        this.stream = stream;
        slots = new Semaphore(count);
        workers = Executors.newFixedThreadPool(count);
    }

    @Scheduled(fixedDelayString = "${geo.api.dispatch-ms:300}")
    public void tick() {
        int capacity = slots.availablePermits();
        if (!batches.enabled() || capacity == 0 || workers.isShutdown()) return;
        try {
            if (stream.isEmpty()) {
                tasks.due(capacity).forEach(id -> submit(id, null));
                return;
            }
            var queue = stream.get();
            var messages = queue.readTasks(capacity);
            if (messages.isEmpty()) {
                var ids = tasks.due(capacity);
                if (ids.isEmpty()) return;
                ids.forEach(tasks::dispatched);
                queue.publishTasks(ids);
                messages = queue.readTasks(capacity);
            }
            for (var message : messages) {
                try {
                    submit(Long.parseLong(message.getBody().get("task")), message.getId());
                } catch (NumberFormatException invalid) {
                    queue.confirmTask(message.getId());
                }
            }
        } catch (RuntimeException failure) {
            LOG.warn("API dispatch deferred ({})", failure.getClass().getSimpleName());
        }
    }

    private void submit(long task, String message) {
        if (!slots.tryAcquire()) return;
        workers.execute(() -> {
            try {
                batches.execute(task);
                if (message != null) stream.orElseThrow().confirmTask(message);
            } catch (RuntimeException failure) {
                // 未确认消息可重领。若请求已发出，必须先等数据库租约过期。
                LOG.warn("API task {} pending ({})", task, failure.getClass().getSimpleName());
            } finally {
                slots.release();
            }
        });
    }

    @PreDestroy
    void stop() {
        workers.shutdown();
        try {
            if (!workers.awaitTermination(20, TimeUnit.SECONDS)) workers.shutdownNow();
        } catch (InterruptedException interrupted) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
