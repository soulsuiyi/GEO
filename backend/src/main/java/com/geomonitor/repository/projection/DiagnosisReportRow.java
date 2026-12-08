package com.geomonitor.repository.projection;

import java.time.LocalDateTime;

public record DiagnosisReportRow(long id, long batchId, Long planId, String status, String ruleVersion, LocalDateTime createdAt, String metricsSnapshot) {}
