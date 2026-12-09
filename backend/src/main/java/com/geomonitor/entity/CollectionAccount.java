package com.geomonitor.entity;

import java.time.LocalDateTime;

/**
 * 企业采集账号，对应 collection_account。
 *
 * @param id 采集账号ID
 * @param enterpriseId 所属企业ID
 * @param platformId 目标平台ID
 * @param alias 账号管理别名
 * @param maskedIdentifier 脱敏账号标识
 * @param status 账号启停状态
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
public record CollectionAccount(long id, long enterpriseId, long platformId, String alias,
                                String maskedIdentifier, String status, LocalDateTime createdAt,
                                LocalDateTime updatedAt) {}
