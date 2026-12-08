package com.geomonitor.repository.projection;

/** 已失败的采集任务，保留平台、渠道和可展示的失败编码。 */
public record MonitoringFailureRow(long taskId, String platform, String sourceLayer, String failureCode) {}
