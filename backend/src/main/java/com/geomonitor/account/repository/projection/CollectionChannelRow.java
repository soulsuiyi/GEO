package com.geomonitor.account.repository.projection;

/**
 * 真实端渠道及所需设备类型。
 *
 * @param id platform_channel.id，渠道ID
 * @param platformId platform.id，目标平台ID
 * @param platformName platform.name，平台名称
 * @param code platform_channel.code，真实端渠道编码
 * @param adapterCode platform_channel.adapter_code，自动采集实现，为空时仅支持人工登记
 * @param deviceType platform_channel.device_type，绑定所需的设备类型
 */
public record CollectionChannelRow(long id, long platformId, String platformName, String code, String deviceType, String adapterCode) {}
