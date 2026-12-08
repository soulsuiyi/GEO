package com.geomonitor.dto;

import java.util.List;

public record CreateMonitoringPlanRequest(String name, Long sourceReportId, int intervalDays, List<Long> platformIds, Integer questionLimit) {
    public CreateMonitoringPlanRequest(String name, Long sourceReportId, int intervalDays) {
        this(name, sourceReportId, intervalDays, null, null);
    }
}
