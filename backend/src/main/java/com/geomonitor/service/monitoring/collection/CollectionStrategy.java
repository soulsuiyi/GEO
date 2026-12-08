package com.geomonitor.service.monitoring.collection;

import java.util.List;

import com.geomonitor.repository.projection.MonitoringChannelRow;
import com.geomonitor.repository.projection.MonitoringFactRow;
import com.geomonitor.repository.projection.MonitoringQuestionRow;

/** 定义采集模式的渠道条件、采样方式及报告口径。策略不负责持久化。 */
public interface CollectionStrategy {
    String mode();

    boolean enabled();

    String ruleVersion();

    /** 需要在短事务外调用外部服务。 */
    boolean external();

    boolean supports(MonitoringChannelRow channel);

    int maxQuestions();

    int defaultQuestionLimit(int available);

    CollectionSample collect(MonitoringChannelRow channel, MonitoringQuestionRow question, List<MonitoringFactRow> facts);

    ChannelSummary summarize(MonitoringChannelRow channel, List<Observation> observations);

    /** 渠道内的一次采样及报告汇总需要的题目元数据。 */
    record Observation(CollectionSample sample, int factCount, String category) {}

    /** 各模式各自保留现有指标 JSON 字段。 */
    interface ChannelSummary {}
}
