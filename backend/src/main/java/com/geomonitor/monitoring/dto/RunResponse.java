package com.geomonitor.monitoring.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 模拟采集返回报告，异步 API 返回可轮询的批次编号。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RunResponse(Long batchId, Long reportId) {}
