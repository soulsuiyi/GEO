package com.geomonitor.dto;

import java.util.List;
import com.geomonitor.repository.projection.DeviceCaptureCitationRow;

/** 真实端回答原文及当前品牌有权回查的证据。 */
public record DeviceCaptureResultResponse(String answer, List<CitationEvidenceResponse> citations, boolean screenshot) {
    public static DeviceCaptureResultResponse from(String answer, List<DeviceCaptureCitationRow> citations, boolean screenshot) {
        return new DeviceCaptureResultResponse(answer,
                citations.stream().map(row -> new CitationEvidenceResponse(row.url(), row.snippet(),
                        row.origin(), row.verificationStatus())).toList(), screenshot);
    }
}
