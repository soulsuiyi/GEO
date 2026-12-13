package com.geomonitor.question.dto;

import java.time.LocalDateTime;

import com.geomonitor.question.entity.Question;

public record QuestionResponse(long id, String category, String userPerspective, String intentType, String questionText, String standardAnswer, String priority, String sourceType, String status, Long confirmedBy, LocalDateTime confirmedAt) {
    public static QuestionResponse from(Question row) {
        return new QuestionResponse(row.id(), row.category(), row.userPerspective(), row.intentType(), row.questionText(), row.standardAnswer(),
                row.priority(), row.sourceType(), row.status(), row.confirmedBy(), row.confirmedAt());
    }
}
