package com.geomonitor.knowledge.repository.projection;

import java.time.LocalDateTime;

/**
 * 按事实版本查询的审核历史。
 *
 * @param revisionId {@code knowledge_review.revision_id}，关联的事实修订版本 ID。
 * @param reviewerId {@code knowledge_review.reviewer_id}，执行审核的账号 ID。
 * @param decision {@code knowledge_review.decision}，审核结论，APPROVED 为通过，REJECTED 为驳回。
 * @param reason {@code knowledge_review.reason}，审核原因或备注，可为空。
 * @param reviewedAt {@code knowledge_review.reviewed_at}，审核发生时间。
 */
public record KnowledgeReviewRow(long revisionId, long reviewerId, String decision, String reason, LocalDateTime reviewedAt) {}
