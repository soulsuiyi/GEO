package com.geomonitor.monitoring.repository.projection;

import java.time.LocalDateTime;

/**
 * 执行计划时加锁读取的计划配置和调度状态。
 *
 * @param questionIds {@code monitor_plan.question_ids}，计划选用的问题 ID 列表以 JSON 文本读取。
 * @param channelIds {@code monitor_plan.channel_ids}，计划选用的采集渠道 ID 列表以 JSON 文本读取。
 * @param intervalDays {@code monitor_plan.interval_days}，计划执行间隔天数
 * @param collectionMode {@code monitor_plan.collection_mode}，模拟或真实 API。
 * @param status {@code monitor_plan.status}，计划状态
 * @param nextRunAt {@code monitor_plan.next_run_at}，下次计划执行时间
 */
public record StoredMonitoringPlanRow(String questionIds, String channelIds, int intervalDays, String collectionMode, String status, LocalDateTime nextRunAt) {}
