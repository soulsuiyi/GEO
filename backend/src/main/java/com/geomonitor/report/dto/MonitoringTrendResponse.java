package com.geomonitor.report.dto;

import java.time.LocalDate;

import com.geomonitor.report.repository.projection.MonitoringTrendRow;

public record MonitoringTrendResponse(LocalDate day, String platform, String sourceLayer, int samples, int mentioned, int recommended,
                                  boolean simulated, int pending) {
    public static MonitoringTrendResponse from(MonitoringTrendRow row) {
        return new MonitoringTrendResponse(row.day(), row.platform(), row.sourceLayer(), row.samples(), row.mentioned(),
                row.recommended(), row.simulated(), row.pending());
    }
}
