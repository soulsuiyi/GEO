package com.geomonitor.collection.manual.repository.projection;

import java.time.LocalDateTime;

/**
 * 审核队列摘要，保留登记时问题及最终审核去向。
 *
 * @param id manual_capture_review.id，采样单ID
 * @param platform platform.name，目标平台名称
 * @param channelCode platform_channel.code，真实端渠道
 * @param question manual_capture_review.question_snapshot 中的原题
 * @param capturedAt manual_capture_review.captured_at，北京时间采样时间
 * @param status manual_capture_review.status，审核状态
 * @param reviewNote manual_capture_review.review_note，待审核或未填写时为空
 * @param batchId manual_capture_review.batch_id，通过后生成
 * @param resultId manual_capture_review.result_id，通过后生成
 */
public record ManualCaptureRow(long id, String platform, String channelCode, String question, LocalDateTime capturedAt,
                               String status, String reviewNote, Long batchId, Long resultId) {}
