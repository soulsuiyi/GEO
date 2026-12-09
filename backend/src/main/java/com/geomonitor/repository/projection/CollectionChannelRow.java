package com.geomonitor.repository.projection;

/**
 * 真实端渠道及所需设备类型。
 *
 * @param id platform_channel.id，渠道ID
 * @param platformId platform.id，目标平台ID
 * @param platformName platform.name，平台名称
 * @param code platform_channel.code，真实端渠道编码
 * @param deviceType platform_channel.device_type，绑定所需的设备类型
 */
public record CollectionChannelRow(long id, long platformId, String platformName, String code, String deviceType) {}
