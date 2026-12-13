package com.geomonitor.platform.entity;

/**
 * {@code platform_channel} 渠道配置中可由平台管理员维护的字段。
 * @param id id，渠道ID
 * @param platformId platform_id，所属平台ID
 * @param code code，渠道编码
 * @param sourceLayer source_layer，来源层 API 或 REAL
 * @param deviceType device_type，所需设备类型，可空
 * @param enabled enabled，是否允许使用渠道
 * @param displayOrder display_order，同平台渠道显示顺序
 * @param adapterCode adapter_code，自动采集实现编码，可空
 */
public record ConfiguredChannel(long id, long platformId, String code, String sourceLayer, String deviceType,
                                boolean enabled, int displayOrder, String adapterCode) {}
