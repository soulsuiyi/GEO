package com.geomonitor.platform.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** 渠道密钥写入参数。 */
public record ChannelApiKeyRequest(@JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String key) {
    @Override
    public String toString() { return "ChannelApiKeyRequest[redacted]"; }
}
