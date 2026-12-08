package com.geomonitor.dto;

import java.time.LocalDateTime;

import com.geomonitor.repository.projection.MonitoringResultRow;

public record MonitoringResultResponse(long id, String platform, String sourceLayer, String questionSnapshot, String answerFullText,
                         LocalDateTime capturedAt, String sourceUrl, String citedSnippet) {
    public static MonitoringResultResponse from(MonitoringResultRow row) {
        return new MonitoringResultResponse(row.id(), row.platform(), row.sourceLayer(), row.questionSnapshot(), row.answerFullText(),
                row.capturedAt(), row.sourceUrl(), row.citedSnippet());
    }
}
