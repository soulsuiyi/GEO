package com.geomonitor.collection.device.repository.projection;

/**
 * 企业品牌的真实端批次任务和结果摘要。
 *
 * @param taskId {@code monitor_task.id}，任务ID
 * @param questionId {@code monitor_task.question_id}，问题ID
 * @param question {@code monitor_task.query_params.question}，建单时的题目快照
 * @param platformCode {@code platform.code}，平台编码
 * @param channelCode {@code platform_channel.code}，真实端渠道编码
 * @param status {@code monitor_task.status}，任务状态
 * @param outcomeCode {@code monitor_task.outcome_code}，任务失败或成功编码，可为空
 * @param resultId {@code monitor_result.id}，无成功结果时为空
 * @param diagnostic 最新一次 {@code monitor_attempt.diagnostic_code}，未上报时为空
 * @param captureMethod {@code monitor_result.capture_method}，无结果时为空，MANUAL 表示经审人工采样
 */
public record DeviceBatchTaskRow(long taskId, long questionId, String question, String platformCode, String channelCode,
                                 String status, String outcomeCode, Long resultId, String diagnostic,
                                 String captureMethod) {}
