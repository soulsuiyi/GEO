package com.geomonitor.knowledge.dto;

import java.time.LocalDateTime;

import com.geomonitor.knowledge.repository.projection.KnowledgeReviewRow;

public record KnowledgeReviewResponse(long revisionId, long reviewerId, String decision, String reason, LocalDateTime reviewedAt) {
    public static KnowledgeReviewResponse from(KnowledgeReviewRow row) {
        return new KnowledgeReviewResponse(row.revisionId(), row.reviewerId(), row.decision(), row.reason(), row.reviewedAt());
    }
}
