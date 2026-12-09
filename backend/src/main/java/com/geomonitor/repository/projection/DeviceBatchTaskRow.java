package com.geomonitor.repository.projection;

/** 企业品牌的真实端批次任务和结果摘要。 */
public record DeviceBatchTaskRow(long taskId, long questionId, String question, String platformCode, String channelCode,
                                 String status, String outcomeCode, Long resultId) {}
