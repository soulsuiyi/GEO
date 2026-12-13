package com.geomonitor.collection.manual.dto;

import java.time.LocalDateTime;

import com.geomonitor.collection.manual.repository.projection.ManualCaptureRow;

/** 人工采样审核列表响应。 */
public record ManualCaptureResponse(long id, String platform, String channelCode, String question, LocalDateTime capturedAt,
                                    String status, String reviewNote, Long batchId, Long resultId) {
    public static ManualCaptureResponse from(ManualCaptureRow row) {
        return new ManualCaptureResponse(row.id(), row.platform(), row.channelCode(), row.question(), row.capturedAt(),
                row.status(), row.reviewNote(), row.batchId(), row.resultId());
    }
}
