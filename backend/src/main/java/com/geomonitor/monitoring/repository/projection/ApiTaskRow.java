package com.geomonitor.monitoring.repository.projection;

import java.time.LocalDateTime;

/** 从任务及其同企业、同品牌批次读取执行快照。attempts 为已登记的请求数，expired 表示上一租约超时。 */
public record ApiTaskRow(long id, long enterpriseId, long brandId, long batchId, long platformId,
                         Long planId, long actor, LocalDateTime windowStart, String platformSnapshot,
                         String queryParams, int attempts, boolean expired) {}
