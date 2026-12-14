package com.geomonitor.report.entity;

import java.time.LocalDateTime;

/**
 * {@code brand_auto_review} 品牌自动核验授权。
 * @param brandId brand_id，启用自动核验的品牌编号
 * @param enterpriseId enterprise_id，品牌所属企业编号
 * @param authorizedBy authorized_by，授权企业管理员的用户编号
 * @param authorizedAt authorized_at，授权时间（北京时间）
 */
public record BrandAutoReview(long brandId, long enterpriseId, long authorizedBy,
                            LocalDateTime authorizedAt) {}
