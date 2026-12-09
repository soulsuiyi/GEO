package com.geomonitor.config;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.geomonitor.service.MonitoringService;
import com.geomonitor.service.monitoring.queue.MonitoringPlanStream;

@Configuration
@EnableScheduling
@Profile("mysql")
public class MonitoringScheduler {
    private static final Logger LOG=LoggerFactory.getLogger(MonitoringScheduler.class);
    private final MonitoringService monitoring;
    private final Optional<MonitoringPlanStream> stream;

    public MonitoringScheduler(MonitoringService monitoring, Optional<MonitoringPlanStream> stream) {
        this.monitoring=monitoring;
        this.stream = stream;
    }

    /** API 和模拟计划共用轮询周期，旧开发配置继续生效。 */
    @Scheduled(fixedDelayString = "${geo.monitoring.poll-ms:${geo.simulation.poll-ms:60000}}")
    public void runDuePlans() {
        var plans = monitoring.duePlans();
        if (stream.isPresent()) {
            try {
                stream.get().dispatch(plans);
            } catch (RuntimeException failure) {
                LOG.warn("Monitoring stream dispatch will retry at the next scan ({})",
                        failure.getClass().getSimpleName());
            }
            return;
        }
        for (var plan : plans) {
            try {
                monitoring.runDue(plan);
            } catch (RuntimeException e) {
                LOG.warn("Monitoring plan {} could not run",plan.id(),e);
            }
        }
    }

    @Scheduled(fixedDelayString = "${geo.redis-streams.consume-ms:5000}")
    public void consumePlans() {
        stream.ifPresent(queue -> {
            try {
                queue.consume();
            } catch (RuntimeException failure) {
                LOG.warn("Monitoring stream consumer will retry ({})", failure.getClass().getSimpleName());
            }
        });
    }
}
