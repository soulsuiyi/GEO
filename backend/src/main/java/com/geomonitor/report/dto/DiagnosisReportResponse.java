package com.geomonitor.report.dto;

import java.time.LocalDateTime;

import com.geomonitor.report.repository.projection.DiagnosisReportRow;

public record DiagnosisReportResponse(long id, long batchId, Long planId, String status, String ruleVersion,
                                      LocalDateTime createdAt, String metricsSnapshot, Long webBatchId) {
    public static DiagnosisReportResponse from(DiagnosisReportRow row) {
        return new DiagnosisReportResponse(row.id(), row.batchId(), row.planId(), row.status(), row.ruleVersion(),
                row.createdAt(), row.metricsSnapshot(), row.webBatchId());
    }
}
