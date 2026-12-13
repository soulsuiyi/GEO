package com.geomonitor.knowledge.repository.projection;

import java.time.LocalDateTime;

/**
 * 品牌事实及选中版本的查询结果。管理列表选最新版本，资料总览选当前有效版本。
 *
 * @param id {@code brand_knowledge.id}，主键，系统自动生成。
 * @param activeRevisionId {@code brand_knowledge.active_revision_id}，当前生效的本条事实版本 ID，未生效时为空。
 * @param revisionId {@code knowledge_revision.id}，主键，系统自动生成。
 * @param revisionNo {@code knowledge_revision.revision_no}，同一条事实下从 1 开始的修订序号。
 * @param factContent {@code knowledge_revision.fact_content}，本次修订保存的品牌事实正文。
 * @param evidenceUrl {@code knowledge_revision.evidence_url}，事实版本的证据链接，未提供时为空。
 * @param effectiveAt {@code knowledge_revision.effective_at}，事实版本生效时间，允许未设置。
 * @param expiresAt {@code knowledge_revision.expires_at}，事实版本的失效时间，未设置时为空。
 * @param status {@code knowledge_revision.status}，版本状态，草稿、待审、通过或驳回。
 */
public record KnowledgeFactRow(long id, Long activeRevisionId, long revisionId, int revisionNo, String factContent, String evidenceUrl, LocalDateTime effectiveAt, LocalDateTime expiresAt, String status) {}
