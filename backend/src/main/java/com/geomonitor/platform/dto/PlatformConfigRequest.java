package com.geomonitor.platform.dto;

public record PlatformConfigRequest(String code, String name, boolean enabled, int displayOrder) {}
