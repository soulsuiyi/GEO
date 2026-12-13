package com.geomonitor.platform.dto;

public record ChannelConfigRequest(String code, String adapterCode, boolean enabled, int displayOrder) {}
