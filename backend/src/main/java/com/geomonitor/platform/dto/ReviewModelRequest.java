package com.geomonitor.platform.dto;

/** key 仅用于替换独立密钥，同渠道留空保留已有独立密钥。 */
public record ReviewModelRequest(long platformId, long channelId, String modelName, int timeoutMs,
                                 boolean useChannelKey, String key, boolean enabled) {
    @Override
    public String toString() { return "ReviewModelRequest[channelId=" + channelId + "]"; }
}
