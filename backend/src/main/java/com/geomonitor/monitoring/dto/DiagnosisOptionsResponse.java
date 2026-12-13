package com.geomonitor.monitoring.dto;

import java.util.List;
import java.util.stream.Collectors;

import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;

/**
 * 当前默认模式的采集选项。
 *
 * @param mode 默认模式编码，所有策略关闭时为 DISABLED
 * @param platforms 此模式下具备可用渠道的平台列表
 */
public record DiagnosisOptionsResponse(String mode, List<PlatformOption> platforms) {
    public static DiagnosisOptionsResponse from(String mode, List<MonitoringChannelRow> channels) {
        var groups = channels.stream().collect(Collectors.groupingBy(MonitoringChannelRow::platformId,
                java.util.LinkedHashMap::new, Collectors.toList()));
        return new DiagnosisOptionsResponse(mode, groups.values().stream().map(rows -> new PlatformOption(
                rows.get(0).platformId(), rows.get(0).name(),
                rows.stream().map(MonitoringChannelRow::layer).distinct().toList())).toList());
    }

    /**
     * 一个可选检测平台。
     *
     * @param id 平台 ID，发起诊断时提交此值
     * @param name 平台展示名称
     * @param layers 当前模式下该平台的可用来源层
     */
    public record PlatformOption(long id, String name, List<String> layers) {}
}
