package com.geomonitor.repository.projection;

import java.time.LocalDateTime;

public record MonitoringResultRow(long id, String platform, String sourceLayer, String questionSnapshot, String answerFullText,
                         LocalDateTime capturedAt, String sourceUrl, String citedSnippet) {}
