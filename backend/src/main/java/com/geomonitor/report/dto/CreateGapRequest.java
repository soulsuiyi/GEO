package com.geomonitor.report.dto;

public record CreateGapRequest(long resultId, String gapType, String description, String evidenceExcerpt) {}
