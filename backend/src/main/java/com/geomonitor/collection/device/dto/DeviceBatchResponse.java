package com.geomonitor.collection.device.dto;

import java.time.LocalDateTime;

import com.geomonitor.collection.device.repository.projection.DeviceBatchRow;

/** 真实端批次汇总。 */
public record DeviceBatchResponse(long id, LocalDateTime createdAt, int total, int succeeded, int failed,
                                  boolean web) {
    public static DeviceBatchResponse from(DeviceBatchRow row) {
        return new DeviceBatchResponse(row.id(), row.createdAt(), row.total(), row.succeeded(), row.failed(),
                row.web());
    }
}
