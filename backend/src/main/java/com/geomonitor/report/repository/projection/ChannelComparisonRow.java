package com.geomonitor.report.repository.projection;

import java.time.LocalDate;

/**
 * 同题对照使用的任务快照和已核验计数。
 *
 * @param questionId monitor_task.question_id，采集题目ID
 * @param question monitor_result.question_snapshot，失败时用 monitor_task.query_params.question，早期失败记录可为空
 * @param platformId platform.id，用于同平台配对
 * @param platform platform.name，平台名称
 * @param channel platform_channel.code，API 或 WEB
 * @param day 北京时间日期，优先取 monitor_result.captured_at，否则取 monitor_task.scheduled_at
 * @param status monitor_task.status，任务状态
 * @param failure monitor_task.outcome_code，按任务记录的结果编码，可为空
 * @param resultId monitor_result.id，无回答时为空
 * @param category monitor_task.query_params.category，建单时的题目分类，可为空
 * @param mentioned 最新 result_assessment.mentioned，尚无判定时为空
 * @param recommended 最新 result_assessment.recommended，尚无判定时为空
 * @param facts 最新判定下 fact_check.verdict 为 CORRECT 或 INCORRECT 的数量
 * @param correct 其中 verdict 为 CORRECT 的数量
 * @param citations monitor_citation.verification_status 为 VALID 或 INVALID 的数量
 * @param valid 其中 verification_status 为 VALID 的数量
 */
public record ChannelComparisonRow(long questionId, String question, long platformId, String platform,
                                   String channel, LocalDate day, String status, String failure,
                                   Long resultId, String category, Boolean mentioned, Boolean recommended,
                                   int facts, int correct, int citations, int valid) {}
