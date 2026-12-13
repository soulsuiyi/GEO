package com.geomonitor.monitoring.dto;

import java.time.LocalDateTime;

import com.geomonitor.monitoring.entity.MonitoringPlan;

public record MonitoringPlanResponse(long id, String name, Long sourceReportId, int intervalDays, String status, LocalDateTime nextRunAt, String collectionMode) {
    public static MonitoringPlanResponse from(MonitoringPlan row) {
        return new MonitoringPlanResponse(row.id(), row.name(), row.sourceReportId(), row.intervalDays(), row.status(),
                row.nextRunAt(), row.collectionMode());
    }
}
