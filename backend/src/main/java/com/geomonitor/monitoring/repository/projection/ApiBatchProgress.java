package com.geomonitor.monitoring.repository.projection;

import java.time.LocalDateTime;

/** 按企业、品牌、批次汇总任务数。计划暂停与批次暂停相互独立，报告在终态事务内生成。 */
public record ApiBatchProgress(long batchId, Long planId, String status, boolean planPaused,
                               LocalDateTime createdAt, int total, int succeeded, int failed,
                               int running, int retrying, int cancelled, Long reportId) {}
