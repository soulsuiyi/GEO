package com.geomonitor.repository.projection;

/**
 * 启用采集渠道及其所属平台。
 *
 * @param id {@code platform_channel.id}，主键，系统自动生成。
 * @param name {@code platform.name}，供页面展示的名称。
 * @param layer {@code platform_channel.source_layer}，来源层，API 为接口采集，REAL 为真实端采集。
 */
public record MonitoringChannelRow(long id, String name, String layer) {}
