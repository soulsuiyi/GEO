package com.geomonitor.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.geomonitor.service.MonitoringService;

@Configuration
@EnableScheduling
@Profile("mysql")
public class MonitoringScheduler {
    private static final Logger LOG=LoggerFactory.getLogger(MonitoringScheduler.class);
    private final MonitoringService monitoring;

    public MonitoringScheduler(MonitoringService monitoring) {
        this.monitoring=monitoring;
    }

    /** API 和模拟计划共用轮询周期，旧开发配置继续生效。 */
    @Scheduled(fixedDelayString = "${geo.monitoring.poll-ms:${geo.simulation.poll-ms:60000}}")
    public void runDuePlans() {
        for (var plan : monitoring.duePlans()) {
            try {
                monitoring.runDue(plan);
            } catch (RuntimeException e) {
                LOG.warn("Monitoring plan {} could not run",plan.id(),e);
            }
        }
    }
}
