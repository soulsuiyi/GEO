package com.geomonitor.dto;

import java.util.List;

/**
 * 发起单次诊断的参数。
 *
 * @param platformIds 用户所选平台 ID，至少包含一个当前模式可用的平台
 * @param questionLimit 题量上限，未传时使用采集策略的默认值
 */
public record CreateDiagnosisRequest(List<Long> platformIds, Integer questionLimit) {}
