package com.geomonitor.dto;

import java.time.LocalDateTime;

public record DiagnosisReportResponse(long id, long batchId, Long planId, String status, String ruleVersion, LocalDateTime createdAt, String metricsSnapshot) {}
