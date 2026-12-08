package com.geomonitor.common.enums;

/** 问题在监测题集中的优先级，影响题目顺序和持续监控的采样策略。 */
public enum QuestionPriority {
    /** 核心问题，在监测题集中优先排序。 */
    CORE,

    /** 一般问题，持续监控的真实端渠道按普通题采样间隔执行。 */
    GENERAL
}
