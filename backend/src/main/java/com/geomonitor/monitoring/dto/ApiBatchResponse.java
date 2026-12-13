package com.geomonitor.monitoring.dto;

import java.time.LocalDateTime;
import com.geomonitor.monitoring.repository.projection.ApiBatchProgress;

/** 前端进度条所需的批次计数，排队中的任务可由总数扣除其他状态得到。 */
public record ApiBatchResponse(long batchId, Long planId, String status, boolean planPaused,
                               LocalDateTime createdAt, int total, int succeeded, int failed,
                               int running, int retrying, int cancelled, Long reportId) {
    public static ApiBatchResponse from(ApiBatchProgress row) {
        return new ApiBatchResponse(row.batchId(), row.planId(), row.status(), row.planPaused(), row.createdAt(),
                row.total(), row.succeeded(), row.failed(), row.running(), row.retrying(), row.cancelled(), row.reportId());
    }
}
