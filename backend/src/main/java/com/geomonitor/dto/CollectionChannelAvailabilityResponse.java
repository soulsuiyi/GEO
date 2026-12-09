package com.geomonitor.dto;

/** 品牌可见的渠道准备状态，不包含账号和设备信息。 */
public record CollectionChannelAvailabilityResponse(long channelId, long platformId, String platformName, String platformCode,
                                                    String channelCode, String status) {}
