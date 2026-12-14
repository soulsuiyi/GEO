package com.geomonitor.platform.dto;

import java.util.List;

import com.geomonitor.platform.entity.CollectionPlatform;
import com.geomonitor.platform.entity.ConfiguredChannel;

public record PlatformConfigResponse(long id, String code, String name, boolean enabled, int displayOrder,
                                     List<Channel> channels) {
    public static PlatformConfigResponse from(CollectionPlatform platform, List<ConfiguredChannel> channels) {
        return new PlatformConfigResponse(platform.id(), platform.code(), platform.name(), platform.enabled(),
                platform.displayOrder(), channels.stream().map(Channel::from).toList());
    }

    public record Channel(long id, String code, String sourceLayer, String deviceType, boolean enabled,
                          int displayOrder, String adapterCode, ChannelConfigRequest.ApiSettings apiSettings) {
        public static Channel from(ConfiguredChannel channel) {
            return new Channel(channel.id(), channel.code(), channel.sourceLayer(), channel.deviceType(),
                    channel.enabled(), channel.displayOrder(), channel.adapterCode(),
                    "API".equals(channel.code()) ? new ChannelConfigRequest.ApiSettings(channel.apiTimeoutMs(),
                            channel.apiRetries(), channel.apiConcurrency(), channel.apiIntervalMs()) : null);
        }
    }
}
