package com.geomonitor.report.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 独立于采集时的报告快照，按当前核验记录重算。 */
public record AnalysisResponse(String version, List<Metrics> platforms, List<Review> reviews,
                               boolean aiEnabled, String target, List<Metrics> preliminary) {
    public record Metrics(String platform, String layer, int questions, int failed, int pending,
                          int mentioned, int recommended, int facts, int correct, int pendingFacts,
                          int citations, int valid, int pendingCitations, int categories,
                          Double mentionRate, Double recommendationRate, Double accuracy, Double validity,
                          Integer score, String grade) {}
    public record Review(long resultId, Boolean mentioned, Boolean recommended, Long reviewer,
                         LocalDateTime reviewedAt, List<Fact> facts, List<Citation> citations, ReviewSuggestion suggestion) {}
    public record Fact(long id, String text, String verdict) {}
    public record Citation(int sequence, String status) {}
}
