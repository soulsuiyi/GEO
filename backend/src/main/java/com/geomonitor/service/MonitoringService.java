package com.geomonitor.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.GapType;
import com.geomonitor.common.enums.MonitoringPlanStatus;
import com.geomonitor.common.enums.QuestionPriority;
import com.geomonitor.dto.CreateDiagnosisRequest;
import com.geomonitor.dto.CreateGapRequest;
import com.geomonitor.dto.DiagnosisOptionsResponse;
import com.geomonitor.dto.CreateMonitoringPlanRequest;
import com.geomonitor.dto.PageRequest;
import com.geomonitor.entity.MonitoringGap;
import com.geomonitor.entity.MonitoringPlan;
import com.geomonitor.repository.MonitoringRepository;
import com.geomonitor.repository.TenantRepository;
import com.geomonitor.repository.projection.DiagnosisReportRow;
import com.geomonitor.repository.projection.DueMonitoringPlanRow;
import com.geomonitor.repository.projection.MonitoringChannelRow;
import com.geomonitor.repository.projection.MonitoringFactRow;
import com.geomonitor.repository.projection.MonitoringFailureRow;
import com.geomonitor.repository.projection.MonitoringQuestionRow;
import com.geomonitor.repository.projection.MonitoringResultRow;
import com.geomonitor.repository.projection.ReportCitationRow;
import com.geomonitor.repository.projection.MonitoringTrendRow;
import com.geomonitor.repository.projection.StoredMonitoringPlanRow;
import com.geomonitor.repository.projection.PageRows;
import com.geomonitor.service.AuthService.Viewer;
import com.geomonitor.service.monitoring.collection.CollectionSample;
import com.geomonitor.service.monitoring.collection.CollectionStrategy;
import com.geomonitor.service.monitoring.collection.CollectionStrategy.ChannelSummary;
import com.geomonitor.service.monitoring.collection.CollectionStrategy.Observation;

import static com.geomonitor.common.constants.MonitoringConstants.SIMULATION_RULE_VERSION;

@Service
@Profile("mysql")
public class MonitoringService {
    private static final TypeReference<List<Long>> IDS = new TypeReference<>() {};
    private final MonitoringRepository repository;
    private final ObjectMapper json;
    private final BrandAccessService brandAccess;
    private final TenantRepository tenants;
    private final List<CollectionStrategy> strategies;
    private final TransactionTemplate transaction;

    public MonitoringService(MonitoringRepository repository, ObjectMapper json, BrandAccessService brandAccess,
                             TenantRepository tenants,
                             List<CollectionStrategy> strategies, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.json = json;
        this.brandAccess = brandAccess;
        this.tenants = tenants;
        this.strategies = List.copyOf(strategies);
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** 返回当前默认采集模式及可选平台，选择范围在提交时再次校验。 */
    public DiagnosisOptionsResponse options(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        return strategies.stream().filter(CollectionStrategy::enabled).findFirst()
                .map(strategy -> DiagnosisOptionsResponse.from(strategy.mode(), availableChannels(strategy)))
                .orElseGet(() -> DiagnosisOptionsResponse.from("DISABLED", List.of()));
    }

    /** 先在准备事务内校验品牌和选择范围，再按策略决定是否在事务外执行。 */
    public long diagnose(Viewer actor, long brandId, CreateDiagnosisRequest input) {
        LongSupplier execution = transaction.execute(status -> {
            CollectionStrategy strategy = currentStrategy();
            brandAccess.requireEditor(actor);
            brandAccess.lockWritableBrand(actor, brandId);
            var channels = selectChannels(strategy, input.platformIds());
            var questions = input.webBatchId() == null
                    ? limitQuestions(strategy, repository.questions(actor.enterpriseId(), brandId), input.questionLimit())
                    : comparisonQuestions(actor.enterpriseId(), brandId, input.webBatchId(), strategy, channels);
            if (questions.isEmpty()) {
                throw KnowledgeService.conflict("请先确认并启用至少一个监测问题");
            }
            return prepareRun(actor.enterpriseId(), brandId, actor.userId(), null, "MANUAL",
                    questions, channels, strategy, input.webBatchId());
        });
        return execution.getAsLong();
    }

    private List<MonitoringQuestionRow> comparisonQuestions(long enterprise, long brand, long webBatch,
                                                           CollectionStrategy strategy, List<MonitoringChannelRow> channels) {
        if (!strategy.external()) {
            throw KnowledgeService.badRequest("同题重跑需要启用 API 采集");
        }
        var web = repository.comparisonRows(enterprise, brand, webBatch, "WEB");
        if (web.isEmpty()) throw KnowledgeService.notFound();
        var platformIds = channels.stream().map(MonitoringChannelRow::platformId).toList();
        var snapshots = web.stream().filter(row -> platformIds.contains(row.platformId())).toList();
        var ids = snapshots.stream().map(row -> row.questionId()).distinct().toList();
        if (ids.isEmpty() || ids.size() > strategy.maxQuestions()
                || snapshots.stream().map(row -> row.platformId()).distinct().count() != platformIds.size()
                || snapshots.size() != ids.size() * platformIds.size()) {
            throw KnowledgeService.badRequest("所选平台需要具有相同网页题集，且题量符合 API 批次上限");
        }
        var questions = repository.selectedQuestions(enterprise, brand, ids).stream()
                .collect(Collectors.toMap(MonitoringQuestionRow::id, question -> question));
        for (var sample : snapshots) {
            var question = questions.get(sample.questionId());
            if (question == null || !question.questionText().equals(sample.question())) {
                throw KnowledgeService.conflict("网页批次的问题已更改，请重新创建网页批次");
            }
        }
        return ids.stream().map(questions::get).toList();
    }

    public List<MonitoringFailureRow> failures(Viewer actor, long brandId, long reportId) {
        var report = report(actor, brandId, reportId);
        return repository.failures(actor.enterpriseId(), brandId, report.batchId());
    }

    public List<DiagnosisReportRow> reports(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        return repository.reports(actor.enterpriseId(), brandId);
    }

    @Transactional(readOnly = true)
    public PageRows<DiagnosisReportRow> reportPage(Viewer actor, long brandId, boolean monitoring, PageRequest page) {
        brandAccess.requireBrand(actor, brandId);
        return repository.reportPage(actor.enterpriseId(), brandId, monitoring, page);
    }

    public DiagnosisReportRow report(Viewer actor, long brandId, long id) {
        brandAccess.requireBrand(actor, brandId);
        return repository.report(actor.enterpriseId(), brandId, id).orElseThrow(KnowledgeService::notFound);
    }

    @Transactional(readOnly = true)
    public ReportResults results(Viewer actor, long brandId, long id) {
        DiagnosisReportRow report = report(actor, brandId, id);
        return new ReportResults(repository.results(actor.enterpriseId(), brandId, report.batchId()),
                repository.reportCitations(actor.enterpriseId(), brandId, report.batchId()).stream()
                        .collect(Collectors.groupingBy(ReportCitationRow::resultId)));
    }

    /** 报告回答与按回答 ID 分组的引用，供接口组装。 */
    public record ReportResults(List<MonitoringResultRow> rows, Map<Long, List<ReportCitationRow>> citations) {}

    public List<MonitoringTrendRow> trends(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        return repository.trends(actor.enterpriseId(), brandId, SIMULATION_RULE_VERSION);
    }

    public List<MonitoringGap> gaps(Viewer actor, long brandId, long reportId) {
        DiagnosisReportRow report = report(actor, brandId, reportId);
        return repository.gaps(actor.enterpriseId(), brandId, report.batchId());
    }

    @Transactional
    public void addGap(Viewer actor, long brandId, long reportId, CreateGapRequest input) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.OPERATOR, EnterpriseRole.REVIEWER)) {
            throw AuthService.forbidden();
        }
        brandAccess.lockWritableBrand(actor, brandId);
        DiagnosisReportRow report = report(actor, brandId, reportId);
        if (!EnumCodes.contains(input.gapType(), GapType.values())) {
            throw KnowledgeService.badRequest("无效的缺口分类");
        }
        String description = AuthService.required(input.description(), 4000,"请填写缺口说明");
        String evidence = AuthService.required(input.evidenceExcerpt(), 4000,"请填写证据摘录");
        String answer = repository.answer(actor.enterpriseId(), brandId, report.batchId(), input.resultId())
                .orElseThrow(KnowledgeService::notFound);
        if (!answer.contains(evidence)) throw KnowledgeService.badRequest("证据摘录须来自该回答原文");
        repository.insertGap(input.resultId(), input.gapType(), description, evidence, actor.userId());
    }

    public List<MonitoringPlan> plans(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        return repository.plans(actor.enterpriseId(), brandId);
    }

    @Transactional
    public long createPlan(Viewer actor, long brandId, CreateMonitoringPlanRequest input) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);
        if (input.intervalDays() < 1 || input.intervalDays() > 30) {
            throw KnowledgeService.badRequest("执行间隔须为 1 至 30 天");
        }
        String name = AuthService.required(input.name(), 150, "请输入计划名称");
        var source = input.sourceReportId() == null ? null
                : repository.report(actor.enterpriseId(), brandId, input.sourceReportId()).orElseThrow(KnowledgeService::notFound);
        // 由历史报告建计划时按原口径找回采集模式，避免受当前默认模式影响。
        CollectionStrategy strategy = source == null ? currentStrategy() : strategies.stream()
                .filter(candidate -> candidate.ruleVersion().equals(source.ruleVersion()))
                .findFirst().filter(CollectionStrategy::enabled).orElseThrow(MonitoringService::modeUnavailable);
        List<Long> questionIds;
        List<Long> channelIds;
        if (source == null) {
            questionIds = limitQuestions(strategy, repository.questions(actor.enterpriseId(), brandId), input.questionLimit())
                    .stream().map(MonitoringQuestionRow::id).toList();
            channelIds = selectChannels(strategy, input.platformIds()).stream().map(MonitoringChannelRow::id).toList();
        } else {
            if (!"READY".equals(source.status())) throw KnowledgeService.conflict("报告尚未完成");
            // 采集失败也会保留任务，继承报告时仍包含失败的渠道。
            var sourceQuestions = repository.batchQuestionIds(actor.enterpriseId(), brandId, source.batchId());
            channelIds = repository.batchChannelIds(actor.enterpriseId(), brandId, source.batchId());
            questionIds = sourceQuestions.isEmpty() ? List.of()
                    : repository.selectedQuestions(actor.enterpriseId(), brandId, sourceQuestions)
                            .stream().map(MonitoringQuestionRow::id).toList();
        }
        if (questionIds.isEmpty() || channelIds.isEmpty()) {
            throw KnowledgeService.conflict("没有仍启用的问题或渠道");
        }
        long planId = repository.insertPlan(actor.enterpriseId(), brandId, actor.userId(), name, input.sourceReportId(),
                write(questionIds), write(channelIds), input.intervalDays(), now().plusDays(input.intervalDays()), strategy.mode());
        auditPlan(actor, brandId, planId, "CREATE");
        return planId;
    }

    @Transactional
    public void changePlan(Viewer actor, long brandId, long id, String status) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);
        if (!EnumCodes.contains(status, MonitoringPlanStatus.values())) {
            throw KnowledgeService.badRequest("无效的计划状态");
        }
        var current = repository.plan(actor.enterpriseId(), brandId, id).orElseThrow(KnowledgeService::notFound);
        if (status.equals(current.status())) return;
        repository.updatePlanStatus(actor.enterpriseId(), brandId, id, status);
        auditPlan(actor, brandId, id, MonitoringPlanStatus.ACTIVE.name().equals(status) ? "RESUME" : "PAUSE");
    }

    public long runNow(Viewer actor, long brandId, long id) {
        LongSupplier execution = transaction.execute(status -> {
            brandAccess.requireEditor(actor);
            brandAccess.lockWritableBrand(actor, brandId);
            var run = preparePlan(actor.enterpriseId(), brandId, id, actor.userId(), null);
            // 审计记录手动启动已受理。各采集样本的成功或失败仍由任务与报告记录。
            auditPlan(actor, brandId, id, "RUN");
            return run;
        });
        return execution.getAsLong();
    }

    private void auditPlan(Viewer actor, long brand, long plan, String action) {
        tenants.audit(actor.enterpriseId(), brand, actor.userId(), action, "MONITOR_PLAN", plan, UUID.randomUUID().toString());
    }

    public List<DueMonitoringPlanRow> duePlans() {
        var enabledModes = strategies.stream().filter(CollectionStrategy::enabled).map(CollectionStrategy::mode).toList();
        return enabledModes.isEmpty() ? List.of() : repository.duePlans(enabledModes);
    }

    public void runDue(DueMonitoringPlanRow due) {
        LongSupplier execution = transaction.execute(status -> repository.lockActiveBrand(due.enterpriseId(), due.brandId())
                ? preparePlan(due.enterpriseId(), due.brandId(), due.id(), due.createdBy(), due.nextRunAt()) : () -> 0L);
        execution.getAsLong();
    }

    public void runQueuedPlan(long enterprise, long brand, long id, LocalDateTime dueAt) {
        repository.queuedPlan(enterprise, brand, id, dueAt).ifPresent(this::runDue);
    }

    private LongSupplier preparePlan(long enterprise, long brand, long id, long actor, LocalDateTime dueAt) {
        boolean scheduled = dueAt != null;
        StoredMonitoringPlanRow plan = repository.plan(enterprise, brand, id).orElseThrow(KnowledgeService::notFound);
        if (!MonitoringPlanStatus.ACTIVE.name().equals(plan.status())) {
            if (scheduled) return () -> 0L;
            throw KnowledgeService.conflict("请先启用计划");
        }
        // 取得计划行锁后复核到期时间，防止多个调度实例执行同一轮。
        if (scheduled && (!dueAt.equals(plan.nextRunAt()) || plan.nextRunAt().isAfter(now()))) return () -> 0L;
        var matchingStrategy = strategies.stream()
                .filter(candidate -> candidate.mode().equals(plan.collectionMode()) && candidate.enabled())
                .findFirst();
        if (scheduled && matchingStrategy.isEmpty()) return () -> 0L;
        CollectionStrategy strategy = matchingStrategy.orElseThrow(MonitoringService::modeUnavailable);
        if (strategy.external() && repository.hasUnfinishedPlanBatch(enterprise, brand, id)) {
            if (scheduled) return () -> 0L;
            throw KnowledgeService.conflict("该计划已有采集批次在运行");
        }
        var questionIds = read(plan.questionIds());
        var channelIds = read(plan.channelIds());
        // 按计划保存的题目 ID 读取，避免题库扩大后受普通候选列表的题量上限影响。
        var questions = questionIds.isEmpty() ? List.<MonitoringQuestionRow>of()
                : repository.selectedQuestions(enterprise, brand, questionIds);
        var channels = availableChannels(strategy).stream().filter(c -> channelIds.contains(c.id())).toList();
        if (questions.isEmpty() || channels.size() != channelIds.size()) {
            if (scheduled) {
                repository.updateNextRun(enterprise, brand, id, now().plusDays(plan.intervalDays()));
                return () -> 0L;
            }
            throw KnowledgeService.conflict("计划中的问题或渠道已停用");
        }
        repository.updateNextRun(enterprise, brand, id, now().plusDays(plan.intervalDays()));
        return prepareRun(enterprise, brand, actor, id, scheduled ? "SCHEDULED" : "MANUAL", questions, channels, strategy, null);
    }

    private LongSupplier prepareRun(long enterprise, long brand, long actor, Long planId, String trigger,
                                    List<MonitoringQuestionRow> questions, List<MonitoringChannelRow> channels,
                                    CollectionStrategy strategy, Long webBatchId) {
        if (channels.isEmpty()) throw KnowledgeService.conflict("暂无启用的采集渠道");
        if (questions.size() > strategy.maxQuestions()) {
            throw KnowledgeService.conflict("单次最多处理 " + strategy.maxQuestions() + " 道已启用问题");
        }
        var start = now();
        // 保存发起时的平台和渠道，供历史汇总回查。
        var coverage = new HashMap<String, Object>(Map.of("mode", strategy.mode(), "channels", channels));
        if (webBatchId != null) coverage.put("webBatchId", webBatchId);
        var platformSnapshot = write(coverage);
        long batchId = repository.insertBatch(enterprise, brand, planId, trigger, start, platformSnapshot);
        var batch = new CollectionBatch(enterprise, brand, actor, planId, batchId, start, platformSnapshot);

        // 读取事实快照后先提交批次，外部调用期间不持有品牌或计划锁。
        var inputs = questions.stream().map(question -> new QuestionSnapshot(question,
                repository.activeFacts(enterprise, brand, question.id()))).toList();
        if (strategy.external()) return () -> collectBatch(batch, inputs, channels, strategy);
        long reportId = collectBatch(batch, inputs, channels, strategy);
        return () -> reportId;
    }

    private long collectBatch(CollectionBatch batch, List<QuestionSnapshot> questions,
                              List<MonitoringChannelRow> channels, CollectionStrategy strategy) {
        List<ChannelSummary> summary = new ArrayList<>();
        for (var channel : channels) {
            List<Observation> observations = new ArrayList<>();
            for (var input : questions) {
                var question = input.question();
                // 持续监控中，真实端渠道的普通题采用 7 天采样间隔。
                if (batch.planId() != null && "REAL".equals(channel.layer())
                        && QuestionPriority.GENERAL.name().equals(question.priority())
                        && repository.sampledRecently(batch.enterprise(), batch.brand(), batch.planId(),
                                question.id(), channel.id())) continue;
                var started = now();
                var sample = strategy.collect(channel, question, input.facts(), () -> apiStopReason(batch, channel));
                var finished = now();

                // 每条外部采样独立回写。先复核企业和品牌仍启用，再保存本条任务与结果。
                if (strategy.external()) {
                    transaction.executeWithoutResult(status -> {
                        lockActiveBrand(batch);
                        saveSample(batch, channel, input, sample, started, finished, strategy.ruleVersion());
                    });
                } else {
                    saveSample(batch, channel, input, sample, started, finished, strategy.ruleVersion());
                }
                observations.add(new Observation(sample, input.facts().size(), question.category()));
            }
            if (!observations.isEmpty()) summary.add(strategy.summarize(channel, observations));
        }
        if (summary.isEmpty()) throw KnowledgeService.conflict("这一轮没有到期的采集样本");
        if (!strategy.external()) {
            return saveReport(batch, batch.start().plusSeconds(1), strategy, summary);
        }
        return transaction.execute(status -> {
            lockActiveBrand(batch);
            var end = now();
            repository.finishBatch(batch.enterprise(), batch.brand(), batch.id(), end);
            return saveReport(batch, end, strategy, summary);
        });
    }

    private void saveSample(CollectionBatch batch, MonitoringChannelRow channel, QuestionSnapshot input,
                            CollectionSample sample, LocalDateTime started, LocalDateTime finished, String ruleVersion) {
        var simulation = sample.simulation();
        if (simulation != null) {
            long result = repository.insertSimulatedResult(batch.enterprise(), batch.brand(), batch.id(), batch.start(),
                    channel, input.question(), write(input.facts()),
                    write(Map.of("simulated", true, "channelId", channel.id())), sample.answer(), sample.model());
            long assessment = repository.insertAssessment(result, ruleVersion, simulation.mentioned(), simulation.recommended());
            for (var fact : input.facts()) {
                repository.insertSimulatedFactCheck(assessment, fact.id(), simulation.accurate());
            }
            if (simulation.cited()) repository.insertSimulatedCitation(result, simulation.valid());
            return;
        }

        // 调用失败仍有任务和尝试记录，报告可以保留被选中但没有回答的平台。
        long task = repository.insertApiTask(batch.enterprise(), batch.brand(), batch.id(), input.question().id(),
                channel.id(), started, finished, sample.failure(), input.question(), channel.adapterCode());
        int attemptNo = 1;
        for (var attempt : sample.attempts()) {
            repository.insertApiAttempt(task, attemptNo++, attempt.startedAt(), attempt.finishedAt(), attempt.failure());
        }
        if (sample.failure() != null) return;
        long result = repository.insertApiResult(batch.enterprise(), batch.brand(), task, input.question(), write(input.facts()),
                write(Map.of("simulated", false, "channelId", channel.id())), sample.answer(), sample.model(), finished);
        int sequence = 1;
        for (var citation : sample.citations()) {
            repository.insertCitation(result, sequence++, citation.url(), citation.snippet(), citation.origin());
        }
    }

    private String apiStopReason(CollectionBatch batch, MonitoringChannelRow channel) {
        if (!repository.isApiChannelCurrent(channel.id(), channel.adapterCode())) return "API_CHANNEL_DISABLED";
        if (batch.planId() != null && !repository.isPlanActive(batch.enterprise(), batch.brand(), batch.planId())) {
            return "API_PLAN_PAUSED";
        }
        return now().isAfter(batch.start().plusMinutes(2)) ? "API_BATCH_TIMEOUT" : null;
    }

    private void lockActiveBrand(CollectionBatch batch) {
        if (!repository.lockActiveBrand(batch.enterprise(), batch.brand())) throw KnowledgeService.notFound();
    }

    private long saveReport(CollectionBatch batch, LocalDateTime end, CollectionStrategy strategy, List<ChannelSummary> summary) {
        return repository.insertReport(batch.enterprise(), batch.brand(), batch.actor(), batch.id(), batch.start(), end,
                strategy.ruleVersion(), batch.platformSnapshot(), write(summary));
    }

    /** Spring 按策略顺序注入列表，首个启用策略用于新建诊断和计划。 */
    private CollectionStrategy currentStrategy() {
        return strategies.stream().filter(CollectionStrategy::enabled).findFirst()
                .orElseThrow(MonitoringService::modeUnavailable);
    }

    private static ResponseStatusException modeUnavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "当前采集模式未启用");
    }

    private List<MonitoringChannelRow> availableChannels(CollectionStrategy strategy) {
        return repository.channels().stream().filter(strategy::supports).toList();
    }

    /** 在当前模式的可用渠道内核对每个选中平台，避免遗漏无效平台后仍执行其余任务。 */
    private List<MonitoringChannelRow> selectChannels(CollectionStrategy strategy, List<Long> platformIds) {
        if (platformIds == null || platformIds.isEmpty() || platformIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw KnowledgeService.badRequest("请选择至少一个可用平台");
        }
        var requested = new HashSet<>(platformIds);
        var channels = availableChannels(strategy).stream().filter(c -> requested.contains(c.platformId())).toList();
        if (channels.stream().map(MonitoringChannelRow::platformId).distinct().count() != requested.size()) {
            throw KnowledgeService.badRequest("所选平台包含不可用渠道");
        }
        return channels;
    }

    private List<MonitoringQuestionRow> limitQuestions(CollectionStrategy strategy, List<MonitoringQuestionRow> questions, Integer limit) {
        int max = strategy.maxQuestions();
        int effective = limit == null ? strategy.defaultQuestionLimit(questions.size()) : limit;
        if (limit != null && (limit < 1 || limit > max)) {
            throw KnowledgeService.badRequest("题量须在 1 至 " + max + " 之间");
        }
        return questions.stream().limit(effective).toList();
    }

    /** 本批题目、标准答案及生效事实，作为回答追溯和本地核验的依据。 */
    private record QuestionSnapshot(MonitoringQuestionRow question, List<MonitoringFactRow> facts) {}

    /** 单轮采集的租户范围、计划关联及发起时快照。 */
    private record CollectionBatch(long enterprise, long brand, long actor, Long planId, long id,
                                   LocalDateTime start, String platformSnapshot) {}

    private static LocalDateTime now() {
        return LocalDateTime.now(BusinessTime.OFFSET);
    }

    private String write(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Unable to write monitoring snapshot", e); }
    }

    private List<Long> read(String value) {
        try { return json.readValue(value, IDS); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Invalid monitor plan", e); }
    }
}
