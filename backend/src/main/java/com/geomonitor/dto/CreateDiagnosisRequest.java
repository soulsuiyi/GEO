package com.geomonitor.dto;

import java.util.List;

/** 显式选择平台，真实 API 联调可限制本轮取题数。 */
public record CreateDiagnosisRequest(List<Long> platformIds, Integer questionLimit) {}
