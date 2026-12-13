package com.geomonitor.account.dto;

/** 将账号绑定到渠道和企业设备。 */
public record CollectionSessionRequest(long channelId, long deviceId, String sessionRef) {}
