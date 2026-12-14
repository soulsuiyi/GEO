package com.geomonitor.platform.dto;

public record ChannelConfigRequest(String code, String adapterCode, boolean enabled, int displayOrder,
                                   ApiSettings apiSettings) {
    /** 旧客户端省略整个对象时保留已有配置，单字段留空时恢复继承。 */
    public record ApiSettings(Integer apiTimeoutMs, Integer apiRetries, Integer apiConcurrency, Integer apiIntervalMs) {}
}
