package com.geomonitor.report.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.geomonitor.collection.strategy.MonitoringMetrics;
import com.geomonitor.report.dto.AnalysisResponse.*;
import com.geomonitor.report.repository.projection.ReviewTaskRow;

/** 一个平台的 API 统计。题目按 ID 去重，失败题不移出分母，事实与引用按采集快照逐条计数。 */
final class PlatformAnalysis {
    private final String platform;
    private final Set<Long> questions = new HashSet<>();
    private final Set<Long> answered = new HashSet<>();
    private final Set<Long> mentioned = new HashSet<>();
    private final Set<Long> recommended = new HashSet<>();
    private final Set<String> categories = new HashSet<>();
    private int pending, facts, correct, pendingFacts, citations, valid, pendingCitations;

    PlatformAnalysis(String platform) {
        this.platform = platform;
    }

    void add(ReviewTaskRow task, List<Fact> checks, List<Citation> sources) {
        add(task,checks,sources,task.mentioned(),task.recommended());
    }

    void add(ReviewTaskRow task, List<Fact> checks, List<Citation> sources, Boolean mention, Boolean recommendation) {
        questions.add(task.questionId());
        if (task.resultId() != null) {
            answered.add(task.questionId());
            if (task.category() != null) categories.add(task.category());
            if (task.assessmentId() == null) pending++;
            if (Boolean.TRUE.equals(mention)) mentioned.add(task.questionId());
            if (Boolean.TRUE.equals(recommendation)) recommended.add(task.questionId());
        }
        for (var fact : checks) {
            facts++;
            if ("CORRECT".equals(fact.verdict())) correct++;
            if ("PENDING".equals(fact.verdict()) && task.resultId() != null) pendingFacts++;
        }
        for (var source : sources) {
            citations++;
            if ("VALID".equals(source.status())) valid++;
            if ("PENDING".equals(source.status())) pendingCitations++;
        }
    }

    Metrics metrics() {
        Double mention = MonitoringMetrics.rate(mentioned.size(),questions.size());
        Double recommendation = MonitoringMetrics.rate(recommended.size(),questions.size());
        Double accuracy = MonitoringMetrics.rate(correct,facts);
        Double validity = MonitoringMetrics.rate(valid,citations);
        Integer score = MonitoringMetrics.score(mention,recommendation,accuracy,validity,valid,categories.size());
        return new Metrics(platform,"API",questions.size(),questions.size()-answered.size(),pending,
                mentioned.size(),recommended.size(),facts,correct,pendingFacts,citations,valid,pendingCitations,
                categories.size(),mention,recommendation,accuracy,validity,score,
                score == null ? null : MonitoringMetrics.grade(score));
    }
}
