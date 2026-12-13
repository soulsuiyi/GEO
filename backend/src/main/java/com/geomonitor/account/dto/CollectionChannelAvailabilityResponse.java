package com.geomonitor.account.dto;

import com.geomonitor.account.repository.projection.CollectionChannelAvailabilityRow;

/** 品牌可见的渠道准备状态，不包含账号和设备信息。 */
public record CollectionChannelAvailabilityResponse(long channelId, long platformId, String platformName, String platformCode,
                                                    String channelCode, String status, String adapterCode) {
    public static CollectionChannelAvailabilityResponse from(CollectionChannelAvailabilityRow row) {
        return new CollectionChannelAvailabilityResponse(row.channelId(), row.platformId(), row.platformName(),
                row.platformCode(), row.channelCode(), row.status(), row.adapterCode());
    }
}
