package com.geomonitor.dto;

import com.geomonitor.repository.projection.CollectionDeviceRow;

/** 设备选择项，不含设备凭据。 */
public record CollectionDeviceResponse(long id, String deviceCode, String deviceType, String status,
                                       boolean credentialConfigured) {
    public static CollectionDeviceResponse from(CollectionDeviceRow row) {
        return new CollectionDeviceResponse(row.id(), row.deviceCode(), row.deviceType(), row.status(),
                row.credentialConfigured());
    }
}
