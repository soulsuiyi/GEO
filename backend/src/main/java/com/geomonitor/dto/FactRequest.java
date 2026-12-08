package com.geomonitor.dto;

import java.time.LocalDateTime;

public record FactRequest(String factContent, String evidenceUrl, LocalDateTime effectiveAt, LocalDateTime expiresAt) {}
