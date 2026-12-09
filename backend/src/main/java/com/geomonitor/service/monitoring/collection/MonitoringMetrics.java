package com.geomonitor.service.monitoring.collection;

/** 同一套指标百分比、加权评分和六档边界，供模拟报告和核验结果汇总使用。 */
public final class MonitoringMetrics {
    private MonitoringMetrics() {}

    public static Double rate(int positive, int evaluated) {
        return evaluated == 0 ? null : Math.round(positive * 10000.0 / evaluated) / 100.0;
    }

    public static Integer score(Double mention, Double recommendation, Double accuracy, Double validity,
                                int validCitations, int categories) {
        if (mention == null || recommendation == null || accuracy == null || validity == null) {
            return null;
        }
        return (int) Math.round(.2 * (mention + (validCitations > 0 ? 100 : 0)) / 2
                + .4 * (recommendation + accuracy) / 2 + .4 * (validity + Math.min(100, 25 * categories)) / 2);
    }

    public static String grade(int score) {
        if (score >= 90) return "主导";
        if (score >= 75) return "健康";
        if (score >= 60) return "成长";
        if (score >= 40) return "边缘";
        if (score >= 20) return "危急";
        return "隐形";
    }
}
