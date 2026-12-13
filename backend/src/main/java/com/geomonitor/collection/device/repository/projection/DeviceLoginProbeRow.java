package com.geomonitor.collection.device.repository.projection;

/**
 * 设备待领取或已经领取的登录验证。
 *
 * @param sessionId collection_account_session.id，待验证的会话绑定
 * @param accountId collection_account_session.account_id，采集账号
 * @param platformCode platform.code，平台编码
 * @param channelCode platform_channel.code，真实端渠道编码
 * @param sessionRef collection_account_session.session_ref，设备侧配置标识
 */
public record DeviceLoginProbeRow(long sessionId, long accountId, String platformCode, String channelCode,
                                 String sessionRef) {}
