package com.geomonitor.platform.entity;

import java.time.LocalDateTime;

/** {@code review_model_config} 平台 AI 核验模型配置。
 * @param id id，配置编号，平台级配置固定为 1
 * @param channelId channel_id，已绑定的 API 渠道编号
 * @param adapterCode adapter_code，保存时绑定的实现编码，改绑后须重新配置
 * @param modelName model_name，核验模型名称
 * @param timeoutMs timeout_ms，核验单次请求超时毫秒数
 * @param useChannelKey use_channel_key，是否复用已保存的渠道密钥
 * @param encryptedKey encrypted_key，独立核验密钥密文，复用渠道时为空
 * @param enabled enabled，是否启用平台级 AI 核验
 * @param updatedBy updated_by，最后保存的平台管理员编号
 * @param updatedAt updated_at，最后保存时间（北京时间）
 */
public record ReviewModelConfig(int id, long channelId, String adapterCode, String modelName, int timeoutMs,
                                boolean useChannelKey, byte[] encryptedKey, boolean enabled, long updatedBy,
                                LocalDateTime updatedAt) {}
