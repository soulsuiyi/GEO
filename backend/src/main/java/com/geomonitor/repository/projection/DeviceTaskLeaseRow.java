package com.geomonitor.repository.projection;

/** 用于回写校验的最近一次设备尝试。 */
public record DeviceTaskLeaseRow(long taskId, long brandId, long batchId, long attemptId, int attemptNo,
                                 long accountId, long sessionId, long channelId, String status, boolean leaseValid) {}
