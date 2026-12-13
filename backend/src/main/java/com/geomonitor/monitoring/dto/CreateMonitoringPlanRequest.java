package com.geomonitor.monitoring.dto;

import java.util.List;

/**
 * 创建持续监控计划的参数。
 *
 * @param name 计划名称
 * @param sourceReportId 来源诊断报告 ID，直接创建时为空
 * @param intervalDays 执行间隔，单位为天
 * @param platformIds 直接创建时选择的平台，从报告创建时继承渠道
 * @param questionLimit 直接创建时限制的题量，未传时使用策略默认值；从报告创建时继承题集
 */
public record CreateMonitoringPlanRequest(String name, Long sourceReportId, int intervalDays, List<Long> platformIds, Integer questionLimit) {
    public CreateMonitoringPlanRequest(String name, Long sourceReportId, int intervalDays) {
        this(name, sourceReportId, intervalDays, null, null);
    }
}
