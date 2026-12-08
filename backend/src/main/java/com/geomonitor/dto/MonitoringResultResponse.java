package com.geomonitor.dto;

import java.time.LocalDateTime;

public record MonitoringResultResponse(long id, String platform, String sourceLayer, String questionSnapshot, String answerFullText,
                         LocalDateTime capturedAt, String sourceUrl, String citedSnippet) {}
