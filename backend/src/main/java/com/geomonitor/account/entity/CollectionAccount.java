package com.geomonitor.account.entity;

import java.time.LocalDateTime;

/**
 * 企业采集账号，对应 collection_account。
 *
 * @param id {@code id}，采集账号ID
 * @param enterpriseId {@code enterprise_id}，所属企业ID
 * @param platformId {@code platform_id}，目标平台ID
 * @param alias {@code alias}，账号管理别名
 * @param maskedIdentifier {@code masked_identifier}，脱敏账号标识，未填写时为空
 * @param status {@code status}，ACTIVE 为启用，DISABLED 为停用
 * @param createdAt {@code created_at}，创建时间
 * @param updatedAt {@code updated_at}，最近更新时间
 */
public record CollectionAccount(long id, long enterpriseId, long platformId, String alias,
                                String maskedIdentifier, String status, LocalDateTime createdAt,
                                LocalDateTime updatedAt) {}
