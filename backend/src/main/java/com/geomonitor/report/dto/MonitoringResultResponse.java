package com.geomonitor.report.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.geomonitor.evidence.dto.CitationEvidenceResponse;
import com.geomonitor.report.repository.projection.MonitoringResultRow;
import com.geomonitor.report.repository.projection.ReportCitationRow;

public record MonitoringResultResponse(long id, String platform, String sourceLayer, String questionSnapshot, String answerFullText,
                         LocalDateTime capturedAt, String sourceUrl, String citedSnippet, String captureMethod,
                         String modelVersion, List<CitationEvidenceResponse> citations) {
    public static MonitoringResultResponse from(MonitoringResultRow row, List<ReportCitationRow> citations) {
        return new MonitoringResultResponse(row.id(), row.platform(), row.sourceLayer(), row.questionSnapshot(), row.answerFullText(),
                row.capturedAt(), row.sourceUrl(), row.citedSnippet(), row.captureMethod(), row.modelVersion(),
                citations.stream().map(citation -> new CitationEvidenceResponse(citation.url(), citation.snippet(),
                        citation.origin(), citation.verificationStatus())).toList());
    }
}
