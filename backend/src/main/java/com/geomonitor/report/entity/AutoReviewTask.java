package com.geomonitor.report.entity;

import java.time.LocalDateTime;

/**
 * {@code auto_review_task} 真实 API 回答异步核验任务。
 * @param resultId result_id，回答编号，每条回答最多一个任务
 * @param enterpriseId enterprise_id，回答所属企业编号
 * @param brandId brand_id，回答所属品牌编号
 * @param reportId report_id，回答所属采集报告编号
 * @param authorizedBy authorized_by，任务创建时的授权管理员编号
 * @param status status，任务状态，PENDING 待处理、RUNNING 运行中、RETRY_WAIT 等待重试、SUCCEEDED 成功、FAILED 失败、SKIPPED 跳过
 * @param attempts attempts，已领取次数，含首次和超时回收前的领取
 * @param dueAt due_at，下一次可领取时间，运行中表示租约截止时间（北京时间）
 * @param leaseId lease_id，本次领取令牌，仅运行中有值
 * @param lastError last_error，最近一次异常或跳过原因编码，不保存模型正文
 * @param createdAt created_at，任务创建时间（北京时间）
 * @param updatedAt updated_at，最近状态变更时间（北京时间）
 */
public record AutoReviewTask(long resultId, long enterpriseId, long brandId,
                            long reportId, long authorizedBy, String status,
                            int attempts, LocalDateTime dueAt, String leaseId,
                            String lastError, LocalDateTime createdAt, LocalDateTime updatedAt) {}
