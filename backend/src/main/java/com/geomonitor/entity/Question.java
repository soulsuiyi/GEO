package com.geomonitor.entity;

import java.time.LocalDateTime;

public record Question(long id, String category, String userPerspective, String intentType, String questionText, String standardAnswer, String priority, String sourceType, String status, Long confirmedBy, LocalDateTime confirmedAt) {}
