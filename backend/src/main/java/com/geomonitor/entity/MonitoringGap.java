package com.geomonitor.entity;

public record MonitoringGap(long id, long resultId, String gapType, String description, String evidenceExcerpt) {}
