package com.geomonitor.question.dto;

import java.util.List;

public record QuestionRequest(String category, String userPerspective, String intentType, String questionText, String standardAnswer, String priority, String sourceType, List<Long> factIds) {}
