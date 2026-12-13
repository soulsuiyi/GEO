package com.geomonitor.collection.strategy;

import java.util.List;
import java.util.function.Supplier;

import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;
import com.geomonitor.monitoring.repository.projection.MonitoringFactRow;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;

/** 定义采集模式的渠道条件、采样方式及报告口径。持久化由监测服务统一处理。 */
public interface CollectionStrategy {
    /** 存入监控计划的采集模式编码，已有计划继续按保存的编码运行。 */
    String mode();

    /** 当前环境是否开启该模式。 */
    boolean enabled();

    /** 报告的口径版本，也用于报告转计划时找回原采集模式。 */
    String ruleVersion();

    /** 需要在短事务外调用外部服务。 */
    boolean external();

    /** 判断已启用渠道是否符合本模式的来源层及平台接入条件。 */
    boolean supports(MonitoringChannelRow channel);

    /** 本模式每个批次允许采集的题量上限。 */
    int maxQuestions();

    /** 用户未指定题量时，按本模式规则从已确认的可用题集中取题。 */
    int defaultQuestionLimit(int available);

    /** 采集一个渠道的一道题，返回回答、引用或失败编码，供监测服务统一写入。 */
    CollectionSample collect(MonitoringChannelRow channel, MonitoringQuestionRow question, List<MonitoringFactRow> facts);

    /** 外部策略在发送前检查停止原因，空值允许继续。 */
    default CollectionSample collect(MonitoringChannelRow channel, MonitoringQuestionRow question,
                                     List<MonitoringFactRow> facts, Supplier<String> stopReason) {
        return collect(channel, question, facts);
    }

    /** 汇总同一渠道的观测，输出该模式的报告口径。 */
    ChannelSummary summarize(MonitoringChannelRow channel, List<Observation> observations);

    /** 渠道内的一次采样及报告汇总需要的题目元数据。 */
    record Observation(CollectionSample sample, int factCount, String category) {}

    /** 各模式各自保留现有指标 JSON 字段。 */
    interface ChannelSummary {}
}
