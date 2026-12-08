package com.geomonitor.dto;

public record CreateMonitoringPlanRequest(String name, Long sourceReportId, int intervalDays) {}
