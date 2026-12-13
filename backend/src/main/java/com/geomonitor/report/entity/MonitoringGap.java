package com.geomonitor.report.entity;

/**
 * 数据库表 {@code gap_finding}。记录四类缺口，支持回查原文与相关引用。
 *
 * @param id {@code id}，主键，系统自动生成。
 * @param resultId {@code result_id}，对应的监测结果 ID。
 * @param gapType {@code gap_type}，缺口类别，分别为没看见、没看懂、不相信、不是答案。
 * @param description {@code description}，缺口描述，用于记录具体问题与判断依据。
 * @param evidenceExcerpt {@code evidence_excerpt}，支持核验或缺口判断的回答原文摘录。
 */
public record MonitoringGap(long id, long resultId, String gapType, String description, String evidenceExcerpt) {}
