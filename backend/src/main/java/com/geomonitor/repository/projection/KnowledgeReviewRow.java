package com.geomonitor.repository.projection;

import java.time.LocalDateTime;

public record KnowledgeReviewRow(long revisionId, long reviewerId, String decision, String reason, LocalDateTime reviewedAt) {}
