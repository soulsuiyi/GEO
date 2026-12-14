package com.geomonitor.scheduler;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.geomonitor.report.service.AutoReviewService;

/** 单独的串行工作线程，模型等待不阻塞采集调度。多实例用 MySQL 跳过已锁定任务。 */
@Component
@Profile("mysql")
public class AutoReviewScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(AutoReviewScheduler.class);
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private final AutoReviewService reviews;

    public AutoReviewScheduler(AutoReviewService reviews) { this.reviews = reviews; }

    @PostConstruct
    void start() {
        worker.scheduleWithFixedDelay(() -> {
            try {
                reviews.executeNext();
            } catch (RuntimeException failure) {
                // 数据库异常时保留租约，到期由其他执行者回收。
                LOG.warn("Automatic review deferred ({})",failure.getClass().getSimpleName());
            }
        },1,1,TimeUnit.SECONDS);
    }

    @PreDestroy
    void stop() { worker.shutdownNow(); }
}
