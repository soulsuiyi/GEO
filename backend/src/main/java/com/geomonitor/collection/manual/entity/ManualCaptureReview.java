package com.geomonitor.collection.manual.entity;

import java.time.LocalDateTime;

/**
 * 人工采样登记与审核，对应 manual_capture_review。
 *
 * @param id {@code id}，人工采样单ID
 * @param enterpriseId {@code enterprise_id}，所属企业ID
 * @param brandId {@code brand_id}，品牌ID
 * @param channelId {@code channel_id}，实际采样渠道ID
 * @param questionId {@code question_id}，题目ID
 * @param questionSnapshot {@code question_snapshot}，登记时的题目、标准答案、分类和事实 JSON 快照
 * @param answer {@code answer}，回答正文
 * @param citations {@code citations}，已验证格式的引用 JSON
 * @param screenshotFileId {@code screenshot_file_id}，截图附件，未上传时为空
 * @param capturedAt {@code captured_at}，人工观察的 北京时间采样时间
 * @param status {@code status}，待审核、通过或驳回
 * @param submittedBy {@code submitted_by}，登记成员ID
 * @param submittedAt {@code submitted_at}，提交时间
 * @param reviewedBy {@code reviewed_by}，审核成员ID，待审核时为空
 * @param reviewedAt {@code reviewed_at}，审核时间，待审核时为空
 * @param reviewNote {@code review_note}，审核意见，驳回时必填
 * @param batchId {@code batch_id}，审核通过后创建的采集批次
 * @param resultId {@code result_id}，审核通过后发布的采集结果
 */
public record ManualCaptureReview(long id, long enterpriseId, long brandId, long channelId, long questionId,
                                  String questionSnapshot, String answer, String citations, Long screenshotFileId,
                                  LocalDateTime capturedAt, String status, long submittedBy, LocalDateTime submittedAt,
                                  Long reviewedBy, LocalDateTime reviewedAt, String reviewNote, Long batchId, Long resultId) {}
