package com.geomonitor.collection.device.dto;

/** 仅在签发时返回设备凭据原文。 */
public record DeviceAgentCredentialResponse(long deviceId, String token) {}
