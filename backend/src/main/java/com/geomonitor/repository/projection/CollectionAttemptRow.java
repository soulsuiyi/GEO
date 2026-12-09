package com.geomonitor.repository.projection;

import java.time.LocalDateTime;

/** 账号实际执行记录，仅返回归属当前企业的任务与设备。 */
public record CollectionAttemptRow(long id, long batchId, long taskId, long brandId, String brandName,
                                   String channelCode, String deviceCode, String status, String errorCode,
                                   LocalDateTime startedAt) {}
