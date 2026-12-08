package com.geomonitor.dto;

import java.util.List;
import java.util.stream.Collectors;

import com.geomonitor.repository.projection.MonitoringChannelRow;

/** 当前采集模式下可选择的平台。 */
public record DiagnosisOptionsResponse(String mode, List<PlatformOption> platforms) {
    public static DiagnosisOptionsResponse from(String mode, List<MonitoringChannelRow> channels) {
        var groups = channels.stream().collect(Collectors.groupingBy(MonitoringChannelRow::platformId,
                java.util.LinkedHashMap::new, Collectors.toList()));
        return new DiagnosisOptionsResponse(mode, groups.values().stream().map(rows -> new PlatformOption(
                rows.get(0).platformId(), rows.get(0).name(),
                rows.stream().map(MonitoringChannelRow::layer).distinct().toList())).toList());
    }

    public record PlatformOption(long id, String name, List<String> layers) {}
}
