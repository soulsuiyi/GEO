package com.geomonitor.knowledge.dto;

import java.time.LocalDateTime;

import com.geomonitor.knowledge.entity.KnowledgeRevision;

public record KnowledgeRevisionResponse(long id, int revisionNo, String factContent, String evidenceUrl, LocalDateTime effectiveAt, LocalDateTime expiresAt, String status, long createdBy, LocalDateTime createdAt) {
    public static KnowledgeRevisionResponse from(KnowledgeRevision row) {
        return new KnowledgeRevisionResponse(row.id(), row.revisionNo(), row.factContent(), row.evidenceUrl(), row.effectiveAt(),
                row.expiresAt(), row.status(), row.createdBy(), row.createdAt());
    }
}
