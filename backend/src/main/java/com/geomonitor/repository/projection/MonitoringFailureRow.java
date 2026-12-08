package com.geomonitor.repository.projection;

/**
 * 失败任务查询结果，关联任务所属渠道与平台。
 *
 * @param taskId {@code monitor_task.id}，失败的采集任务 ID
 * @param platform {@code platform.name}，平台展示名称
 * @param sourceLayer {@code platform_channel.source_layer}，本次任务的来源层
 * @param failureCode {@code monitor_task.outcome_code}，任务失败原因编码
 */
public record MonitoringFailureRow(long taskId, String platform, String sourceLayer, String failureCode) {}
