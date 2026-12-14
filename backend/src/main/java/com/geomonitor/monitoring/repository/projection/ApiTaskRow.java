package com.geomonitor.monitoring.repository.projection;

import java.time.LocalDateTime;

/** 请求参数取自 platform_channel，领取时读取，空值继承服务端配置。其余字段从任务及其同企业、同品牌批次读取执行快照。attempts 为已登记的请求数，expired 表示上一租约超时。 */
public record ApiTaskRow(long id, long enterpriseId, long brandId, long batchId, long platformId,
                         Long planId, long actor, LocalDateTime windowStart, String platformSnapshot,
                         String queryParams, Integer apiTimeoutMs, Integer apiRetries, Integer apiConcurrency, Integer apiIntervalMs,
                         int attempts, boolean expired) {}
