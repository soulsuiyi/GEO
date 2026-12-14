package com.geomonitor.report.repository.projection;

import java.time.LocalDate;

/**
 * 按 北京时间日期、平台和来源层汇总的趋势。样本、提及和推荐均按问题 ID 去重。
 *
 * @param day 模拟用采集日，真实 API 用报告生成日，均为北京时间。
 * @param platform {@code platform.name}，供页面展示的名称。
 * @param sourceLayer {@code monitor_result.source_layer}，来源层，API 为接口采集，REAL 为真实端采集。
 * @param samples 当日该平台与来源层的不同监测问题数，真实 API 包括失败题。
 * @param simulated 是否模拟采集，避免同名平台与真实数据混合。
 * @param pending 尚未人工判定的成功回答条数。
 * @param mentioned 当日该平台与来源层下至少一次提及品牌的不同问题数。
 * @param recommended 当日该平台与来源层下至少一次推荐品牌的不同问题数。
 */
public record MonitoringTrendRow(LocalDate day, String platform, String sourceLayer, int samples, int mentioned, int recommended,
                                  boolean simulated, int pending) {}
