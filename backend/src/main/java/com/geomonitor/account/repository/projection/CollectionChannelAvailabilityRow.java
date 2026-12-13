package com.geomonitor.account.repository.projection;

/**
 * 品牌可用渠道查询，不包含具体账号或设备信息。
 *
 * @param channelId {@code platform_channel.id}，真实端渠道
 * @param platformId {@code platform.id}，目标平台
 * @param platformName {@code platform.name}，平台显示名称
 * @param platformCode {@code platform.code}，用于识别平台
 * @param channelCode {@code platform_channel.code}，采集渠道编码
 * @param adapterCode platform_channel.adapter_code，自动采集实现，为空时仅支持人工登记
 * @param status 已授权且已签发凭据的设备会话状态，优先返回 VERIFIED，没有可用会话时为 NO_CONFIRMED_SESSION
 */
public record CollectionChannelAvailabilityRow(long channelId, long platformId, String platformName, String platformCode,
                                               String channelCode, String status, String adapterCode) {}
