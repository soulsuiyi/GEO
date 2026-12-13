package com.geomonitor.collection.device.dto;

import java.time.Instant;

/** 采集设备执行一次任务所需的数据，不包含第三方登录凭据。 */
public record DeviceCollectionLeaseResponse(long taskId, long batchId, long deviceId, String leaseToken,
                                            Instant expiresAt, String platformCode, String channelCode,
                                            String sessionRef, String question) {}
