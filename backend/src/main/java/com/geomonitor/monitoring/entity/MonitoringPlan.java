package com.geomonitor.monitoring.entity;

import java.time.LocalDateTime;

/**
 * 数据库表 {@code monitor_plan}。持续监控计划
 *
 * @param id {@code id}，监控计划 ID
 * @param name {@code name}，计划名称
 * @param sourceReportId {@code source_report_id}，用于预填计划的诊断报告 ID
 * @param intervalDays {@code interval_days}，计划执行间隔天数
 * @param status {@code status}，计划状态
 * @param collectionMode {@code collection_mode}，计划的采集方式。
 * @param nextRunAt {@code next_run_at}，下次计划执行时间
 */
public record MonitoringPlan(long id, String name, Long sourceReportId, int intervalDays, String status, LocalDateTime nextRunAt, String collectionMode) {}
