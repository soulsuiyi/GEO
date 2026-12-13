package com.geomonitor.collection.device.repository.projection;

import java.time.LocalDateTime;

/**
 * 当前企业品牌的设备采集批次摘要。
 *
 * @param id monitor_batch.id，批次ID
 * @param createdAt monitor_batch.created_at，批次创建时间
 * @param total 批次下 monitor_task 的总数
 * @param succeeded monitor_task.status 为 SUCCEEDED 的数量
 * @param failed monitor_task.status 为 FAILED 的数量
 * @param web 批次至少包含一个 platform_channel.code 为 WEB 的任务
 */
public record DeviceBatchRow(long id, LocalDateTime createdAt, int total, int succeeded, int failed, boolean web) {}
