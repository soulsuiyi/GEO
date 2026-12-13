package com.geomonitor.monitoring.repository.projection;

/**
 * 启用采集渠道及其所属平台。
 *
 * @param id {@code platform_channel.id}，主键，系统自动生成。
 * @param platformId {@code platform.id}，用于区分用户选择的平台。
 * @param platformCode {@code platform.code}，用于路由至对应的模型服务。
 * @param name {@code platform.name}，供页面展示的名称。
 * @param layer {@code platform_channel.source_layer}，来源层，API 为接口采集，REAL 为真实端采集。
 * @param adapterCode {@code platform_channel.adapter_code}，本次可用的注册实现编码，可空。
 */
public record MonitoringChannelRow(long id, long platformId, String platformCode, String name, String layer, String adapterCode) {}
