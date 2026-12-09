package com.geomonitor.entity;

import java.time.LocalDateTime;

/**
 * 采集账号的品牌使用授权，对应 collection_account_brand。
 *
 * @param id 品牌授权ID
 * @param enterpriseId 所属企业ID
 * @param accountId 采集账号ID
 * @param brandId 获准使用账号的品牌ID
 * @param createdAt 授权创建时间
 */
public record CollectionAccountBrand(long id, long enterpriseId, long accountId, long brandId,
                                     LocalDateTime createdAt) {}
