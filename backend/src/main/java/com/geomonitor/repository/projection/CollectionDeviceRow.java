package com.geomonitor.repository.projection;

/** 企业设备选择项。 */
public record CollectionDeviceRow(long id, String deviceCode, String deviceType, String status,
                                  boolean credentialConfigured) {}
