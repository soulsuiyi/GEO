package com.geomonitor.dto;

import com.geomonitor.repository.projection.CollectionChannelRow;

/** 采集渠道及所需设备类型。 */
public record CollectionChannelResponse(long id, long platformId, String platformName, String code,
                                        String deviceType) {
    public static CollectionChannelResponse from(CollectionChannelRow row) {
        return new CollectionChannelResponse(row.id(), row.platformId(), row.platformName(), row.code(),
                row.deviceType());
    }
}
