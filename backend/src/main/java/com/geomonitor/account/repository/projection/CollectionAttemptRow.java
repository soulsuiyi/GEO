package com.geomonitor.account.repository.projection;

import java.time.LocalDateTime;

/**
 * 账号实际执行记录，仅返回归属当前企业的任务与设备。
 *
 * @param id monitor_attempt.id，执行尝试ID
 * @param batchId monitor_task.batch_id，所属采集批次
 * @param taskId monitor_task.id，采集任务ID
 * @param brandId monitor_task.brand_id，发起采集的品牌
 * @param brandName brand.name，品牌名称
 * @param channelCode platform_channel.code，实际采集渠道
 * @param deviceCode collection_device.device_code，实际执行设备编码
 * @param status monitor_attempt.status，本次尝试状态
 * @param errorCode monitor_attempt.error_code，成功时为空
 * @param diagnosticCode monitor_attempt.diagnostic_code，设备未上报时为空
 * @param startedAt monitor_attempt.started_at，本次尝试开始时间
 */
public record CollectionAttemptRow(long id, long batchId, long taskId, long brandId, String brandName,
                                   String channelCode, String deviceCode, String status, String errorCode, String diagnosticCode,
                                   LocalDateTime startedAt) {}
