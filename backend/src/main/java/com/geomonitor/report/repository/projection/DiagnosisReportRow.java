package com.geomonitor.report.repository.projection;

import java.time.LocalDateTime;

/**
 * 诊断报告查询结果，关联报告对应的采集批次。
 *
 * @param id {@code baseline_report.id}，主键，系统自动生成。
 * @param batchId {@code baseline_report.batch_id}，报告对应的采集批次 ID。本查询只返回能关联到批次的报告。
 * @param planId {@code monitor_batch.plan_id}，所属持续监控计划，独立诊断为空。
 * @param status {@code baseline_report.status}，报告生成状态，待生成、已生成或失败。
 * @param ruleVersion {@code baseline_report.rule_version}，用于评估、汇总或生成报告的统计口径版本。
 * @param createdAt {@code baseline_report.created_at}，记录创建时间。
 * @param metricsSnapshot {@code baseline_report.metrics_snapshot}，报告在指定窗口和口径下的指标快照。
 * @param webBatchId 发起 API 采集时关联的同题网页批次，普通报告为空。
 */
public record DiagnosisReportRow(long id, long batchId, Long planId, String status, String ruleVersion,
                                 LocalDateTime createdAt, String metricsSnapshot, Long webBatchId) {}
