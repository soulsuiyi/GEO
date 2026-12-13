package com.geomonitor.knowledge.dto;

import java.time.LocalDateTime;

import com.geomonitor.knowledge.repository.projection.KnowledgeFactRow;

public record KnowledgeFactResponse(long id, Long activeRevisionId, long revisionId, int revisionNo, String factContent, String evidenceUrl, LocalDateTime effectiveAt, LocalDateTime expiresAt, String status) {
    public static KnowledgeFactResponse from(KnowledgeFactRow row) {
        return new KnowledgeFactResponse(row.id(), row.activeRevisionId(), row.revisionId(), row.revisionNo(), row.factContent(),
                row.evidenceUrl(), row.effectiveAt(), row.expiresAt(), row.status());
    }
}
