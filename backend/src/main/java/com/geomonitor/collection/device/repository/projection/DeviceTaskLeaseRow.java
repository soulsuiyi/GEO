package com.geomonitor.collection.device.repository.projection;

/**
 * 用于回写校验的最近一次设备尝试。
 *
 * @param taskId monitor_task.id，当前任务
 * @param brandId monitor_task.brand_id，发起采集的品牌
 * @param batchId monitor_task.batch_id，任务所属批次
 * @param attemptId monitor_attempt.id，最近一次执行尝试
 * @param attemptNo monitor_attempt.attempt_no，从 1 开始的尝试序号
 * @param accountId monitor_attempt.collection_account_id，执行使用的采集账号
 * @param sessionId monitor_attempt.collection_session_id，执行使用的绑定会话
 * @param channelId monitor_task.channel_id，监测渠道
 * @param status monitor_task.status，任务状态
 * @param leaseValid monitor_task.lease_expires_at 晚于查询时的数据库北京时间
 */
public record DeviceTaskLeaseRow(long taskId, long brandId, long batchId, long attemptId, int attemptNo,
                                 long accountId, long sessionId, long channelId, String status, boolean leaseValid) {}
