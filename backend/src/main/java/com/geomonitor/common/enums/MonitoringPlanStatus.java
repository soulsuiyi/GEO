package com.geomonitor.common.enums;

/** 持续监控计划的运行状态。 */
public enum MonitoringPlanStatus {
    /** 启用，可立即运行，也可在到期时由调度器执行。 */
    ACTIVE,

    /** 暂停，计划保留，恢复启用后才可运行。 */
    PAUSED
}
