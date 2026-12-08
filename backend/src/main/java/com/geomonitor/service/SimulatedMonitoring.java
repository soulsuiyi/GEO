package com.geomonitor.service;

import java.util.HashSet;
import java.util.Set;

/** 为本地联调生成可重复的模拟回答，并按渠道汇总诊断指标。 */
final class SimulatedMonitoring {
    private SimulatedMonitoring() {}

    static Sample collect(long questionId, long channelId, String channelName, String fact) {
        // 同一问题和渠道生成可重复的模拟样本，便于比对联调结果。
        int seed = Math.floorMod(questionId*17+channelId*3, 10);
        boolean mentioned = seed < 8;
        boolean recommended = seed < 5;
        boolean cited = seed%3 != 0;
        boolean valid = cited && seed < 8;
        String answer="【模拟】"+channelName+"答复。"+(mentioned?"样本提及目标品牌。":"样本未提及目标品牌。")
                +(recommended?"样本推荐目标品牌。":"样本未推荐目标品牌。")
                +(fact == null?"": "证据样例："+fact.substring(0,
                    Math.min(fact.length(), 240)));
        return new Sample(answer, mentioned, recommended, seed < 8, cited, valid);
    }

    record Sample(String answer, boolean mentioned, boolean recommended, boolean accurate, boolean cited, boolean valid) {}

    private static Double rate(int hits, int count) {
        // 分母为零时交由报告显示「无样本」，与存在样本但命中率为 0% 区分。
        return count == 0 ? null : Math.round(hits*10000.0/count)/100.0;
    }

    private static String grade(int score) {
        if (score >= 90) return "主导";
        if (score >= 75) return "健康";
        if (score >= 60) return "成长";
        if (score >= 40) return "边缘";
        if (score >= 20) return "危急";
        return "隐形";
    }

    /** 累计一个渠道的样本、事实和引用统计，供该渠道生成汇总指标与诊断分数。 */
    static final class Tally {
        int samples, mentions, recommendations, facts, correct, citations, valid;
        final Set<String> scenarios = new HashSet<>();
        void record(Sample sample, int standards, String category) {
            samples++;
            if (sample.mentioned()) mentions++;
            if (sample.recommended()) recommendations++;
            facts+=standards;
            if (sample.accurate()) correct+=standards;
            if (sample.cited()) citations++;
            if (sample.valid()) valid++;
            scenarios.add(category);
        }
        boolean hasSamples() {
            return samples > 0;
        }

        Summary summary(String platform, String layer) {
            Double mention = rate(mentions, samples);
            Double recommendation = rate(recommendations, samples);
            Double accuracy = rate(correct, facts);
            Double validity = rate(valid, citations);
            // 各诊断维度内的子项等权；缺少事实或引用的统计分母时，不计算总分。
            Integer score = accuracy == null || validity == null ? null : (int)Math.round(
                    .2*(mention+(valid > 0 ? 100 : 0))/2+.4*(recommendation+accuracy)/2
                    +.4*(validity+25*scenarios.size())/2);
            return new Summary(platform, layer, samples, mention, recommendation, accuracy, validity,
                    score, score == null ? null : grade(score));
        }
    }
    record Summary(String platform, String layer, int samples, Double mentioned, Double recommended, Double accuracy,
                          Double citationValidity, Integer score, String grade) {}
}
