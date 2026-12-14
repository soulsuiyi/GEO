package com.geomonitor.platform.dto;

/** 管理端仅显示密钥是否已保存，不返回明文或密文。 */
public record ReviewModelResponse(boolean configured, boolean enabled, boolean ready, Long channelId,
                                  String modelName, int timeoutMs, boolean useChannelKey, boolean hasKey) {}
