package com.geomonitor.dto;

import java.time.LocalDateTime;

/** 设备检查目标平台登录状态所需的会话定位信息。 */
public record DeviceLoginProbeResponse(long sessionId, String probeToken, LocalDateTime expiresAt,
                                       String platformCode, String channelCode, String sessionRef) {}
