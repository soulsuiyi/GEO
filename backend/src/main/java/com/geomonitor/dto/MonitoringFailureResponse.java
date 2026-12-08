package com.geomonitor.dto;

import com.geomonitor.repository.projection.MonitoringFailureRow;

/** 报告中未取得回答的采集任务。 */
public record MonitoringFailureResponse(long taskId, String platform, String sourceLayer, String failureCode) {
    public static MonitoringFailureResponse from(MonitoringFailureRow row) {
        return new MonitoringFailureResponse(row.taskId(), row.platform(), row.sourceLayer(), row.failureCode());
    }
}
