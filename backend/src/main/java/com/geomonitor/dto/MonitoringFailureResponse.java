package com.geomonitor.dto;

import com.geomonitor.repository.projection.MonitoringFailureRow;

/**
 * 报告中未取得回答的采集任务。
 *
 * @param taskId 对应的采集任务 ID
 * @param platform 任务所属平台的展示名称
 * @param sourceLayer 任务所属来源层
 * @param failureCode 用于报告展示的标准失败编码
 */
public record MonitoringFailureResponse(long taskId, String platform, String sourceLayer, String failureCode) {
    public static MonitoringFailureResponse from(MonitoringFailureRow row) {
        return new MonitoringFailureResponse(row.taskId(), row.platform(), row.sourceLayer(), row.failureCode());
    }
}
