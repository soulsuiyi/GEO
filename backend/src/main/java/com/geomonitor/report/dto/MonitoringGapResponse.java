package com.geomonitor.report.dto;

import com.geomonitor.report.entity.MonitoringGap;

public record MonitoringGapResponse(long id, long resultId, String gapType, String description, String evidenceExcerpt) {
    public static MonitoringGapResponse from(MonitoringGap row) {
        return new MonitoringGapResponse(row.id(), row.resultId(), row.gapType(), row.description(), row.evidenceExcerpt());
    }
}
