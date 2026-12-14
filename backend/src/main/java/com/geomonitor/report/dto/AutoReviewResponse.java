package com.geomonitor.report.dto;

import java.time.LocalDateTime;

import com.geomonitor.report.entity.AutoReviewTask;

/** 授权与任务查询均不暴露内部租约、密钥或原文。 */
public record AutoReviewResponse(boolean enabled, boolean modelReady) {
    public record Setting(Boolean enabled) {}
    public record Task(long resultId, String status, int attempts, int retryCount, LocalDateTime nextRetryAt,
                       String lastError, LocalDateTime updatedAt) {
        public static Task from(AutoReviewTask row) {
            return new Task(row.resultId(),row.status(),row.attempts(),Math.max(0,row.attempts()-1),
                    "RETRY_WAIT".equals(row.status()) ? row.dueAt() : null,row.lastError(),row.updatedAt());
        }
    }
}
