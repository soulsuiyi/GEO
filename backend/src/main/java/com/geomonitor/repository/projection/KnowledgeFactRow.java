package com.geomonitor.repository.projection;

import java.time.LocalDateTime;

public record KnowledgeFactRow(long id, Long activeRevisionId, long revisionId, int revisionNo, String factContent, String evidenceUrl, LocalDateTime effectiveAt, LocalDateTime expiresAt, String status) {}
