package com.geomonitor.report.dto;

import java.time.LocalDate;
import java.util.List;

/** 同平台、同日、同题快照的 API 与网页对照。 */
public record ChannelComparisonResponse(long apiReportId, long webBatchId, List<ChannelSummary> channels,
                                        List<QuestionPair> pairs) {
    public record ChannelSummary(String platform, String channel, int tasks, int succeeded, int failed,
                                 int pending, int paired, Double mentioned, Double recommended,
                                 Double accuracy, Double citationValidity, Integer score, String grade) {}

    public record QuestionPair(String platform, LocalDate day, long questionId, String question,
                               Sample api, Sample web, boolean paired) {}

    public record Sample(String status, String failure, Long resultId) {}
}
