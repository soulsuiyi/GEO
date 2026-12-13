package com.geomonitor.account.dto;

import java.time.LocalDateTime;

import com.geomonitor.account.repository.projection.CollectionAttemptRow;

/** 按账号回查的最近采集记录。 */
public record CollectionAttemptResponse(long id, long batchId, long taskId, long brandId,
                                        String brandName, String channelCode, String deviceCode,
                                        String status, String errorCode, String diagnosticCode, LocalDateTime startedAt) {
    public static CollectionAttemptResponse from(CollectionAttemptRow row) {
        return new CollectionAttemptResponse(row.id(), row.batchId(), row.taskId(), row.brandId(), row.brandName(),
                row.channelCode(), row.deviceCode(), row.status(), row.errorCode(), row.diagnosticCode(),
                row.startedAt());
    }
}
