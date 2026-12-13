package com.geomonitor.collection.device.repository.projection;

/**
 * 来自有效设备和品牌授权的候选任务及绑定会话。
 *
 * @param taskId monitor_task.id，待领取任务
 * @param batchId monitor_task.batch_id，任务所属批次
 * @param accountId collection_account.id，选中的账号
 * @param sessionId collection_account_session.id，选中的会话绑定
 * @param platformCode platform.code，平台编码
 * @param channelCode platform_channel.code，真实端渠道编码
 * @param sessionRef collection_account_session.session_ref，设备侧配置标识
 * @param question monitor_task.query_params.question，建单时保存的题目正文
 */
public record DeviceTaskCandidateRow(long taskId, long batchId, long accountId, long sessionId,
                                     String platformCode, String channelCode, String sessionRef, String question) {}
