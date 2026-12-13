package com.geomonitor.monitoring.dto;

import java.util.List;

/**
 * 发起单次诊断的参数。
 *
 * @param platformIds 用户所选平台 ID，至少包含一个当前模式可用的平台
 * @param questionLimit 题量上限，未传时使用采集策略的默认值
 * @param webBatchId 可选网页批次；传入时复用其中同一平台的已确认题集
 */
public record CreateDiagnosisRequest(List<Long> platformIds, Integer questionLimit, Long webBatchId) {
    public CreateDiagnosisRequest(List<Long> platformIds, Integer questionLimit) {
        this(platformIds, questionLimit, null);
    }
}
