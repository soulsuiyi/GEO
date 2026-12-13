package com.geomonitor.report.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.collection.strategy.MonitoringMetrics;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.report.dto.ChannelComparisonResponse;
import com.geomonitor.report.dto.ChannelComparisonResponse.ChannelSummary;
import com.geomonitor.report.dto.ChannelComparisonResponse.QuestionPair;
import com.geomonitor.report.dto.ChannelComparisonResponse.Sample;
import com.geomonitor.report.repository.ReportRepository;
import com.geomonitor.report.repository.projection.ChannelComparisonRow;
import com.geomonitor.security.service.AuthService.Viewer;

import static com.geomonitor.common.constants.MonitoringConstants.API_RULE_VERSION;

@Service
@Profile("mysql")
public class ChannelComparisonService {
    private final ReportRepository repository;
    private final BrandAccessService brands;

    public ChannelComparisonService(ReportRepository repository, BrandAccessService brands) {
        this.repository = repository;
        this.brands = brands;
    }

    @Transactional(readOnly = true)
    public ChannelComparisonResponse compare(Viewer actor, long brand, long reportId, long webBatchId) {
        brands.requireBrand(actor, brand);
        long enterprise = actor.enterpriseId();
        var report = repository.report(enterprise, brand, reportId).orElseThrow(BusinessErrors::notFound);
        if (!API_RULE_VERSION.equals(report.ruleVersion())) {
            throw BusinessErrors.badRequest("请选择 API 采集报告");
        }
        var api = repository.comparisonRows(enterprise, brand, report.batchId(), "API");
        var web = repository.comparisonRows(enterprise, brand, webBatchId, "WEB");
        if (web.isEmpty()) throw BusinessErrors.notFound();

        var apiByQuestion = byQuestion(api);
        var webByQuestion = byQuestion(web);
        var keys = new LinkedHashSet<>(apiByQuestion.keySet());
        keys.addAll(webByQuestion.keySet());
        var all = new ArrayList<>(api);
        all.addAll(web);
        Map<ChannelKey, Tally> tallies = new LinkedHashMap<>();
        all.forEach(row -> tallies.computeIfAbsent(ChannelKey.from(row), ignored -> new Tally()).recordTask(row));

        var pairs = new ArrayList<QuestionPair>();
        // 固定以平台、北京时间日期、题目 ID 与题目正文快照配对。未配到的结果也保留。
        for (var key : keys) {
            var left = apiByQuestion.get(key);
            var right = webByQuestion.get(key);
            var row = left == null ? right : left;
            boolean paired = left != null && right != null && key.question() != null;
            if (paired) {
                boolean bothAnswered = left.resultId() != null && right.resultId() != null;
                tallies.get(ChannelKey.from(left)).recordPair(left, bothAnswered);
                tallies.get(ChannelKey.from(right)).recordPair(right, bothAnswered);
            }
            pairs.add(new QuestionPair(row.platform(), row.day(), row.questionId(), row.question(),
                    sample(left), sample(right), paired));
        }
        pairs.sort(java.util.Comparator.comparing(QuestionPair::platform).thenComparing(QuestionPair::day)
                .thenComparingLong(QuestionPair::questionId));
        var channels = tallies.entrySet().stream().map(entry -> entry.getValue().summary(entry.getKey())).toList();
        return new ChannelComparisonResponse(reportId, webBatchId, channels, pairs);
    }

    private static Map<QuestionKey, ChannelComparisonRow> byQuestion(List<ChannelComparisonRow> rows) {
        Map<QuestionKey, ChannelComparisonRow> byQuestion = new LinkedHashMap<>();
        for (var row : rows) {
            byQuestion.put(new QuestionKey(row.platformId(), row.day(), row.questionId(), row.question()), row);
        }
        return byQuestion;
    }

    private static Sample sample(ChannelComparisonRow row) {
        if (row == null) return null;
        String failure = row.resultId() == null ? row.failure() : null;
        return new Sample(row.status(), failure, row.resultId());
    }

    private record QuestionKey(long platformId, LocalDate day, long questionId, String question) {}

    private record ChannelKey(long platformId, String platform, String channel) {
        static ChannelKey from(ChannelComparisonRow row) {
            return new ChannelKey(row.platformId(), row.platform(), row.channel());
        }
    }

    private static final class Tally {
        int total, succeeded, failed, paired;
        int mentions, mentionEvaluated, recommendations, recommendationEvaluated;
        int correct, facts, valid, citations;
        final HashSet<String> categories = new HashSet<>();

        void recordTask(ChannelComparisonRow row) {
            total++;
            if ("SUCCEEDED".equals(row.status())) succeeded++;
            if ("FAILED".equals(row.status()) || "CANCELLED".equals(row.status())) failed++;
        }

        void recordPair(ChannelComparisonRow row, boolean bothAnswered) {
            paired++;
            if (!bothAnswered) return;
            if (row.mentioned() != null) {
                mentionEvaluated++;
                if (row.mentioned()) mentions++;
            }
            if (row.recommended() != null) {
                recommendationEvaluated++;
                if (row.recommended()) recommendations++;
            }
            facts += row.facts();
            correct += row.correct();
            citations += row.citations();
            valid += row.valid();
            if (row.category() != null) categories.add(row.category());
        }

        ChannelSummary summary(ChannelKey key) {
            var mention = MonitoringMetrics.rate(mentions, mentionEvaluated);
            var recommendation = MonitoringMetrics.rate(recommendations, recommendationEvaluated);
            var accuracy = MonitoringMetrics.rate(correct, facts);
            var validity = MonitoringMetrics.rate(valid, citations);
            var score = categories.isEmpty() ? null
                    : MonitoringMetrics.score(mention, recommendation, accuracy, validity, valid, categories.size());
            return new ChannelSummary(key.platform(), key.channel(), total, succeeded, failed, total - succeeded - failed,
                    paired, mention, recommendation, accuracy, validity, score,
                    score == null ? null : MonitoringMetrics.grade(score));
        }
    }
}
