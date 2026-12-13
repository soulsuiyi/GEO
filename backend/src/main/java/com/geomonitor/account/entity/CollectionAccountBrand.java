package com.geomonitor.account.entity;

import java.time.LocalDateTime;

/**
 * 采集账号的品牌使用授权，对应 collection_account_brand。
 *
 * @param id {@code id}，品牌授权ID
 * @param enterpriseId {@code enterprise_id}，所属企业ID
 * @param accountId {@code account_id}，采集账号ID
 * @param brandId {@code brand_id}，获准使用账号的品牌ID
 * @param createdAt {@code created_at}，授权创建时间
 */
public record CollectionAccountBrand(long id, long enterpriseId, long accountId, long brandId,
                                     LocalDateTime createdAt) {}
