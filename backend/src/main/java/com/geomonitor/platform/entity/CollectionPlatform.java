package com.geomonitor.platform.entity;

/**
 * {@code platform} 平台目录。
 * @param id id，平台ID
 * @param code code，固定的平台编码
 * @param name name，平台名称
 * @param enabled enabled，是否允许使用平台
 * @param displayOrder display_order，平台显示顺序
 * @param apiNextAt api_next_at，本平台下一次允许派发 API 请求的北京时间，多实例共享
 */
public record CollectionPlatform(long id, String code, String name, boolean enabled, int displayOrder,
                                 java.time.LocalDateTime apiNextAt) {}
