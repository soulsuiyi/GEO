package com.geomonitor.monitoring.repository.projection;

import java.time.LocalDateTime;

/**
 * 调度器读取的到期计划，仅包含执行所需的标识。
 *
 * @param id {@code monitor_plan.id}，监控计划 ID
 * @param enterpriseId {@code monitor_plan.enterprise_id}，所属企业 ID
 * @param brandId {@code monitor_plan.brand_id}，所属品牌 ID
 * @param collectionMode {@code monitor_plan.collection_mode}，采集模式。
 * @param createdBy {@code monitor_plan.created_by}，创建人账号 ID
 * @param nextRunAt {@code monitor_plan.next_run_at}，本轮计划的 北京时间到期时间
 */
public record DueMonitoringPlanRow(long id, long enterpriseId, long brandId, long createdBy, String collectionMode,
                                   LocalDateTime nextRunAt) {}
