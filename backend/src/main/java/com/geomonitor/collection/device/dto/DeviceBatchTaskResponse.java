package com.geomonitor.collection.device.dto;

import com.geomonitor.collection.device.repository.projection.DeviceBatchTaskRow;

/** 批次内的任务状态和证据索引。 */
public record DeviceBatchTaskResponse(long taskId, long questionId, String question, String platformCode,
                                      String channelCode, String status, String outcomeCode,
                                      Long resultId, String diagnostic, String captureMethod) {
    public static DeviceBatchTaskResponse from(DeviceBatchTaskRow row) {
        return new DeviceBatchTaskResponse(row.taskId(), row.questionId(), row.question(), row.platformCode(),
                row.channelCode(), row.status(), row.outcomeCode(), row.resultId(),
                row.diagnostic(), row.captureMethod());
    }
}
