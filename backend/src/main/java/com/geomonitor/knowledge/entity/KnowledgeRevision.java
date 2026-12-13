package com.geomonitor.knowledge.entity;

import java.time.LocalDateTime;

/**
 * 数据库表 {@code knowledge_revision}。保留事实正文、证据、有效期及审核状态。
 *
 * @param id {@code id}，主键，系统自动生成。
 * @param revisionNo {@code revision_no}，同一条事实下从 1 开始的修订序号。
 * @param factContent {@code fact_content}，本次修订保存的品牌事实正文。
 * @param evidenceUrl {@code evidence_url}，事实版本的证据链接，未提供时为空。
 * @param effectiveAt {@code effective_at}，事实版本生效时间，允许未设置。
 * @param expiresAt {@code expires_at}，事实版本的失效时间，未设置时为空。
 * @param status {@code status}，版本状态，草稿、待审、通过或驳回。
 * @param createdBy {@code created_by}，创建记录的账号 ID。
 * @param createdAt {@code created_at}，记录创建时间。
 */
public record KnowledgeRevision(long id, int revisionNo, String factContent, String evidenceUrl, LocalDateTime effectiveAt, LocalDateTime expiresAt, String status, long createdBy, LocalDateTime createdAt) {}
