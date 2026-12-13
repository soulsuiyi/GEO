package com.geomonitor.platform.entity;

/**
 * {@code channel_api_key} 的密钥配置。
 * @param channelId channel_id，平台 API 渠道ID
 * @param adapterCode adapter_code，密钥绑定的采集实现编码
 * @param encryptedKey encrypted_key，带随机 nonce 的认证密文，空表示已清除
 */
public record ChannelApiKey(long channelId, String adapterCode, byte[] encryptedKey) {}
