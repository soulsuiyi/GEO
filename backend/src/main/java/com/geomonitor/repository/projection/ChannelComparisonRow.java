package com.geomonitor.repository.projection;

import java.time.LocalDate;

/** 同题对照使用的任务快照和已核验计数。 */
public record ChannelComparisonRow(long questionId, String question, long platformId, String platform,
                                   String channel, LocalDate day, String status, String failure,
                                   Long resultId, String category, Boolean mentioned, Boolean recommended,
                                   int facts, int correct, int citations, int valid) {}
