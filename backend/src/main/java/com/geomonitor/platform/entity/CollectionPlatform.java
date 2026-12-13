package com.geomonitor.platform.entity;

/**
 * {@code platform} 平台目录。
 * @param id id，平台ID
 * @param code code，固定的平台编码
 * @param name name，平台名称
 * @param enabled enabled，是否允许使用平台
 * @param displayOrder display_order，平台显示顺序
 */
public record CollectionPlatform(long id, String code, String name, boolean enabled, int displayOrder) {}
