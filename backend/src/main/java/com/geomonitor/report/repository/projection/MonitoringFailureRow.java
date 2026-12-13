package com.geomonitor.report.repository.projection;

/**
 * 失败任务及单次请求记录。未发出请求的任务也会返回。
 *
 * @param taskId {@code monitor_task.id}，失败的采集任务 ID
 * @param platform {@code platform.name}，平台展示名称
 * @param sourceLayer {@code platform_channel.source_layer}，本次任务的来源层
 * @param failureCode {@code monitor_task.outcome_code}，任务失败原因编码
 * @param question {@code monitor_task.query_params.question}，建单时题目快照，旧记录可为空
 * @param attemptNo {@code monitor_attempt.attempt_no}，从 1 开始的请求序号，未记录请求时为空
 * @param attemptFailureCode {@code monitor_attempt.error_code}，单次请求失败编码
 * @param durationMs {@code monitor_attempt.duration_ms}，单次请求耗时，单位毫秒
 */
public record MonitoringFailureRow(long taskId, String platform, String sourceLayer, String failureCode,
                                   String question, Integer attemptNo, String attemptFailureCode, Long durationMs) {}
