package com.geomonitor.monitoring.service;

import java.util.List;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.collection.strategy.CollectionStrategy;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.monitoring.dto.CreateDiagnosisRequest;
import com.geomonitor.monitoring.dto.DiagnosisOptionsResponse;
import com.geomonitor.monitoring.repository.MonitoringRepository;
import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;
import com.geomonitor.report.repository.ReportRepository;
import com.geomonitor.security.service.AuthService.Viewer;

/** 单次诊断及网页同题重跑，保持选题、平台与历史快照一致。 */
@Service
@Profile("mysql")
public class DiagnosisService {
    private final BrandAccessService brandAccess;
    private final MonitoringRepository repository;
    private final ReportRepository reports;
    private final MonitoringSelection selection;
    private final BatchExecutionService batches;
    private final TransactionTemplate transaction;

    public DiagnosisService(BrandAccessService brandAccess, MonitoringRepository repository, ReportRepository reports,
                            MonitoringSelection selection, BatchExecutionService batches, PlatformTransactionManager manager) {
        this.brandAccess = brandAccess;
        this.repository = repository;
        this.reports = reports;
        this.selection = selection;
        this.batches = batches;
        this.transaction = new TransactionTemplate(manager);
    }

    /** 返回当前默认采集模式及可选平台，选择范围在提交时再次校验。 */
    public DiagnosisOptionsResponse options(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        return selection.defaultStrategy()
                .map(strategy -> DiagnosisOptionsResponse.from(strategy.mode(), selection.availableChannels(strategy)))
                .orElseGet(() -> DiagnosisOptionsResponse.from("DISABLED", List.of()));
    }

    /** 先在准备事务内校验品牌和选择范围，再按策略决定是否在事务外执行。 */
    public long diagnose(Viewer actor, long brandId, CreateDiagnosisRequest input) {
        LongSupplier execution = transaction.execute(status -> {
            CollectionStrategy strategy = selection.currentStrategy();
            brandAccess.requireEditor(actor);
            brandAccess.lockWritableBrand(actor, brandId);
            var channels = selection.selectChannels(strategy, input.platformIds());
            var questions = input.webBatchId() == null
                    ? selection.limitQuestions(strategy, repository.questions(actor.enterpriseId(), brandId), input.questionLimit())
                    : comparisonQuestions(actor.enterpriseId(), brandId, input.webBatchId(), strategy, channels);
            if (questions.isEmpty()) {
                throw BusinessErrors.conflict("请先确认并启用至少一个监测问题");
            }
            return batches.prepareRun(actor.enterpriseId(), brandId, actor.userId(), null, "MANUAL",
                    questions, channels, strategy, input.webBatchId());
        });
        return execution.getAsLong();
    }

    private List<MonitoringQuestionRow> comparisonQuestions(long enterprise, long brand, long webBatch,
                                                           CollectionStrategy strategy, List<MonitoringChannelRow> channels) {
        if (!strategy.external()) {
            throw BusinessErrors.badRequest("同题重跑需要启用 API 采集");
        }
        var web = reports.comparisonRows(enterprise, brand, webBatch, "WEB");
        if (web.isEmpty()) throw BusinessErrors.notFound();
        var platformIds = channels.stream().map(MonitoringChannelRow::platformId).toList();
        var snapshots = web.stream().filter(row -> platformIds.contains(row.platformId())).toList();
        var ids = snapshots.stream().map(row -> row.questionId()).distinct().toList();
        if (ids.isEmpty() || ids.size() > strategy.maxQuestions()
                || snapshots.stream().map(row -> row.platformId()).distinct().count() != platformIds.size()
                || snapshots.size() != ids.size() * platformIds.size()) {
            throw BusinessErrors.badRequest("所选平台需要具有相同网页题集，且题量符合 API 批次上限");
        }
        var questions = repository.selectedQuestions(enterprise, brand, ids).stream()
                .collect(Collectors.toMap(MonitoringQuestionRow::id, question -> question));
        for (var sample : snapshots) {
            var question = questions.get(sample.questionId());
            if (question == null || !question.questionText().equals(sample.question())) {
                throw BusinessErrors.conflict("网页批次的问题已更改，请重新创建网页批次");
            }
        }
        return ids.stream().map(questions::get).toList();
    }
}
