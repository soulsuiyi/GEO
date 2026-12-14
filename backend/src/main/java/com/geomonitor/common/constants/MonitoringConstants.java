package com.geomonitor.common.constants;

/** 监测模块写入结果和报告时共用的常量。 */
public final class MonitoringConstants {
    /** 模拟判定和指标汇总的规则版本，随结果与报告保存，供趋势查询区分口径。 */
    public static final String SIMULATION_RULE_VERSION = "SIMULATION-V1";

    /** 已存计划的模拟采集模式编码。 */
    public static final String SIMULATED_MODE = "SIMULATED";
    /** 已存计划的真实 API 采集模式编码。 */
    public static final String API_MODE = "API";
    /** 真实 API 已采集、待正式判定的报告口径。 */
    public static final String API_RULE_VERSION = "API-CAPTURE-V1";

    /** 全量分母、人工判定的 API 报告评分口径。 */
    public static final String REVIEW_VERSION = "API-REVIEW-V1";

    private MonitoringConstants() {}
}
