package com.geomonitor.collection.strategy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import com.geomonitor.collection.strategy.CollectionSample.SimulationAssessment;
import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;
import com.geomonitor.monitoring.repository.projection.MonitoringFactRow;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;

import static com.geomonitor.common.constants.MonitoringConstants.SIMULATED_MODE;
import static com.geomonitor.common.constants.MonitoringConstants.SIMULATION_RULE_VERSION;

/** 为本地联调生成可重复的模拟回答，并按渠道汇总诊断指标。 */
@Component
@Profile("mysql")
@Order(10)
final class SimulatedCollectionStrategy implements CollectionStrategy {
    private final boolean enabled;

    SimulatedCollectionStrategy(@Value("${GEO_SIMULATION_ENABLED:false}") boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String mode() { return SIMULATED_MODE; }

    @Override
    public boolean enabled() { return enabled; }

    @Override
    public String ruleVersion() { return SIMULATION_RULE_VERSION; }

    @Override
    public boolean external() { return false; }

    @Override
    /** 模拟模式可按各已启用渠道生成对应来源层的样本。 */
    public boolean supports(MonitoringChannelRow channel) { return true; }

    @Override
    public int maxQuestions() { return 100; }

    @Override
    public int defaultQuestionLimit(int available) { return available; }

    @Override
    public CollectionSample collect(MonitoringChannelRow channel, MonitoringQuestionRow question, List<MonitoringFactRow> facts) {
        String fact = facts.isEmpty() ? null : facts.get(0).factContent();
        // 同一问题和渠道生成可重复的模拟样本，便于比对联调结果。
        int seed = Math.floorMod(question.id()*17+channel.id()*3, 10);
        boolean mentioned = seed < 8;
        boolean recommended = seed < 5;
        boolean cited = seed%3 != 0;
        boolean valid = cited && seed < 8;
        String answer="【模拟】"+channel.name()+"答复。"+(mentioned?"样本提及目标品牌。":"样本未提及目标品牌。")
                +(recommended?"样本推荐目标品牌。":"样本未推荐目标品牌。")
                +(fact == null?"": "证据样例："+fact.substring(0,
                    Math.min(fact.length(), 240)));
        return new CollectionSample(answer, SIMULATION_RULE_VERSION, List.of(), null,
                new SimulationAssessment(mentioned, recommended, seed < 8, cited, valid));
    }

    @Override
    public ChannelSummary summarize(MonitoringChannelRow channel, List<Observation> observations) {
        var tally = new Tally();
        for (var item : observations) {
            tally.record(item.sample().simulation(), item.factCount(), item.category());
        }
        return tally.summary(channel.name(), channel.layer());
    }

    /** 累计一个渠道的样本、事实和引用统计，供该渠道生成汇总指标与诊断分数。 */
    static final class Tally {
        int samples, mentions, recommendations, facts, correct, citations, valid;
        final Set<String> scenarios = new HashSet<>();
        void record(SimulationAssessment sample, int standards, String category) {
            samples++;
            if (sample.mentioned()) mentions++;
            if (sample.recommended()) recommendations++;
            facts+=standards;
            if (sample.accurate()) correct+=standards;
            if (sample.cited()) citations++;
            if (sample.valid()) valid++;
            scenarios.add(category);
        }
        Summary summary(String platform, String layer) {
            Double mention = MonitoringMetrics.rate(mentions, samples);
            Double recommendation = MonitoringMetrics.rate(recommendations, samples);
            Double accuracy = MonitoringMetrics.rate(correct, facts);
            Double validity = MonitoringMetrics.rate(valid, citations);
            // 各诊断维度内的子项等权；缺少事实或引用的统计分母时，不计算总分。
            Integer score = MonitoringMetrics.score(mention, recommendation, accuracy, validity, valid, scenarios.size());
            return new Summary(platform, layer, samples, mention, recommendation, accuracy, validity,
                    score, score == null ? null : MonitoringMetrics.grade(score));
        }
    }
    /** 模拟模式的渠道汇总。缺少对应分母时，该百分比或综合评分为空。 */
    record Summary(String platform, String layer, int samples, Double mentioned, Double recommended, Double accuracy,
                          Double citationValidity, Integer score, String grade) implements ChannelSummary {}
}
