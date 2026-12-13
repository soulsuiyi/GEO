package com.geomonitor.collection.device.dto;

import com.geomonitor.common.enums.DeviceDiagnosticCode;
import com.geomonitor.common.enums.DeviceLoginProbeOutcome;

/** 设备验证结果与对应的领取凭证。 */
public record DeviceLoginProbeResultRequest(String probeToken, DeviceLoginProbeOutcome outcome,
                                            DeviceDiagnosticCode diagnostic) {}
