package com.geomonitor.repository.projection;

/** 真实端渠道及所需设备类型。 */
public record CollectionChannelRow(long id, long platformId, String platformName, String code, String deviceType) {}
