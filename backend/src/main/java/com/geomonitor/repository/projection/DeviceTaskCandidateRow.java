package com.geomonitor.repository.projection;

/** 来自有效设备和品牌授权的候选任务及绑定会话。 */
public record DeviceTaskCandidateRow(long taskId, long batchId, long accountId, long sessionId,
                                     String platformCode, String channelCode, String sessionRef, String question) {}
