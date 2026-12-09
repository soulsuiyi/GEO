package com.geomonitor.dto;

import com.geomonitor.common.enums.DeviceLoginProbeOutcome;

/** 设备验证结果与对应的领取凭证。 */
public record DeviceLoginProbeResultRequest(String probeToken, DeviceLoginProbeOutcome outcome) {}
