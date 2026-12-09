package com.geomonitor.dto;

import java.time.LocalDateTime;

/** 采集设备执行一次任务所需的数据，不包含第三方登录凭据。 */
public record DeviceCollectionLeaseResponse(long taskId, long batchId, long deviceId, String leaseToken,
                                            LocalDateTime expiresAt, String platformCode, String channelCode,
                                            String sessionRef, String question) {}
