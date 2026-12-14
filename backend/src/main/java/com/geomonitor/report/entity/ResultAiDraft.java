package com.geomonitor.report.entity;

import java.time.LocalDateTime;

/**
 * {@code result_ai_draft} 真实 API 回答的 AI 核验建议。
 * @param resultId result_id，采集回答编号，每条回答最多一份模型建议
 * @param enterpriseId enterprise_id，回答所属企业编号
 * @param brandId brand_id，回答所属品牌编号
 * @param requestId request_id，本轮分析请求标识，防止迟到响应覆盖新请求
 * @param suggestion suggestion，模型、品牌、判定及证据建议，生成期间为空
 * @param createdBy created_by，发起分析的企业成员用户编号
 * @param createdAt created_at，分析请求发起时间（北京时间）
 */
public record ResultAiDraft(long resultId, long enterpriseId, long brandId, String requestId,
                            String suggestion, long createdBy, LocalDateTime createdAt) {}
