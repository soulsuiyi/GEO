package com.geomonitor.entity;

import java.time.LocalDateTime;

public record MonitoringPlan(long id, String name, Long sourceReportId, int intervalDays, String status, LocalDateTime nextRunAt) {}
