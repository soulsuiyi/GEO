package com.geomonitor.entity;

import java.time.LocalDateTime;

public record KnowledgeRevision(long id, int revisionNo, String factContent, String evidenceUrl, LocalDateTime effectiveAt, LocalDateTime expiresAt, String status, long createdBy, LocalDateTime createdAt) {}
