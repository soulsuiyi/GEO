package com.geomonitor.report.repository.projection;

import java.time.LocalDate;

/**
 * 按 北京时间日期、平台和来源层汇总的趋势。样本、提及和推荐均按问题 ID 去重。
 *
 * @param day 采集时间所属的 北京时间日期。
 * @param platform {@code platform.name}，供页面展示的名称。
 * @param sourceLayer {@code monitor_result.source_layer}，来源层，API 为接口采集，REAL 为真实端采集。
 * @param samples 当日该平台与来源层下有监测结果的不同问题数。
 * @param mentioned 当日该平台与来源层下至少一次提及品牌的不同问题数。
 * @param recommended 当日该平台与来源层下至少一次推荐品牌的不同问题数。
 */
public record MonitoringTrendRow(LocalDate day, String platform, String sourceLayer, int samples, int mentioned, int recommended) {}
