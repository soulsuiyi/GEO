package com.geomonitor.repository.projection;

/** 设备待领取或已经领取的登录验证。 */
public record DeviceLoginProbeRow(long sessionId, long accountId, String platformCode, String channelCode,
                                 String sessionRef) {}
