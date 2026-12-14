package com.geomonitor.report.repository.projection;

import java.time.LocalDateTime;

/** 批次任务关联平台、原文和人工判定。失败任务保留题目及采集时的事实版本，resultId 为空。 */
public record ReviewTaskRow(long platformId, String platform, long questionId, String category, Long resultId,
                            String question, String answer, String factSnapshot, Boolean mentioned, Boolean recommended, Long reviewer,
                            LocalDateTime reviewedAt, Long assessmentId) {}
