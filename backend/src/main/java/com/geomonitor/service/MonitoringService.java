package com.geomonitor.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.function.LongSupplier;

import org.springframework.beans.factory.annotation.Value;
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
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.GapType;
import com.geomonitor.common.enums.MonitoringPlanStatus;
import com.geomonitor.common.enums.QuestionPriority;
import com.geomonitor.dto.CreateDiagnosisRequest;
import com.geomonitor.dto.CreateGapRequest;
import com.geomonitor.dto.DiagnosisOptionsResponse;
import com.geomonitor.dto.CreateMonitoringPlanRequest;
import com.geomonitor.entity.MonitoringGap;
import com.geomonitor.entity.MonitoringPlan;
import com.geomonitor.repository.MonitoringRepository;
import com.geomonitor.repository.projection.DiagnosisReportRow;
import com.geomonitor.repository.projection.DueMonitoringPlanRow;
import com.geomonitor.repository.projection.MonitoringChannelRow;
import com.geomonitor.repository.projection.MonitoringFactRow;
import com.geomonitor.repository.projection.MonitoringFailureRow;
import com.geomonitor.repository.projection.MonitoringQuestionRow;
import com.geomonitor.repository.projection.MonitoringResultRow;
import com.geomonitor.repository.projection.MonitoringTrendRow;
import com.geomonitor.repository.projection.StoredMonitoringPlanRow;
import com.geomonitor.service.AuthService.Viewer;
import com.geomonitor.service.SimulatedMonitoring.Summary;
import com.geomonitor.service.SimulatedMonitoring.Tally;

import static com.geomonitor.common.constants.MonitoringConstants.SIMULATION_RULE_VERSION;

@Service
@Profile("mysql")
public class MonitoringService {
    private static final TypeReference<List<Long>> IDS = new TypeReference<>() {};
    private final MonitoringRepository repository;
    private final ObjectMapper json;
    private final BrandAccessService brandAccess;
    private static final String API = "API";
    private static final String SIMULATED = "SIMULATED";
    private static final String API_RULE_VERSION = "API-CAPTURE-V1";
    private static final int MAX_API_QUESTIONS = 10;
    private final boolean simulationEnabled;
    private final boolean apiEnabled;
    private final ModelApiClient apiClient;
    private final TransactionTemplate transaction;

    public MonitoringService(MonitoringRepository repository, ObjectMapper json, BrandAccessService brandAccess,
                             ModelApiClient apiClient, PlatformTransactionManager transactionManager,
                             @Value("${GEO_SIMULATION_ENABLED:false}") boolean simulationEnabled,
                             @Value("${GEO_REAL_API_ENABLED:false}") boolean apiEnabled) {
        this.repository = repository;
        this.json = json;
        this.brandAccess = brandAccess;
        this.simulationEnabled = simulationEnabled;
        this.apiEnabled = apiEnabled;
        this.apiClient = apiClient;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public DiagnosisOptionsResponse options(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        String mode = currentMode();
        return DiagnosisOptionsResponse.from(mode, availableChannels(mode));
    }

    public long diagnose(Viewer actor, long brandId, CreateDiagnosisRequest input) {
        LongSupplier execution = transaction.execute(status -> {
            String mode = currentMode();
            ensureMode(mode);
            brandAccess.requireEditor(actor);
            brandAccess.lockWritableBrand(actor, brandId);
            var channels = selectChannels(mode, input.platformIds());
            var questions = limitQuestions(mode, repository.questions(actor.enterpriseId(), brandId), input.questionLimit());
            if (questions.isEmpty()) {
                throw KnowledgeService.conflict("请先确认并启用至少一个监测问题");
            }
            return prepareRun(actor.enterpriseId(), brandId, actor.userId(), null, "MANUAL", questions, channels, mode);
        });
        return execution.getAsLong();
    }

    public List<MonitoringFailureRow> failures(Viewer actor, long brandId, long reportId) {
        var report = report(actor, brandId, reportId);
        return repository.failures(actor.enterpriseId(), brandId, report.batchId());
    }

    public List<DiagnosisReportRow> reports(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        return repository.reports(actor.enterpriseId(), brandId);
    }

    public DiagnosisReportRow report(Viewer actor, long brandId, long id) {
        brandAccess.requireBrand(actor, brandId);
        return repository.report(actor.enterpriseId(), brandId, id).orElseThrow(KnowledgeService::notFound);
    }

    public List<MonitoringResultRow> results(Viewer actor, long brandId, long id) {
        DiagnosisReportRow report = report(actor, brandId, id);
        return repository.results(actor.enterpriseId(), brandId, report.batchId());
    }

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
        var questions = repository.questions(actor.enterpriseId(), brandId);
        var source = input.sourceReportId() == null ? null
                : repository.report(actor.enterpriseId(), brandId, input.sourceReportId()).orElseThrow(KnowledgeService::notFound);
        String mode = source == null ? currentMode() : API_RULE_VERSION.equals(source.ruleVersion()) ? API : SIMULATED;
        ensureMode(mode);
        List<Long> questionIds;
        List<Long> channelIds;
        if (source == null) {
            questionIds = limitQuestions(mode, questions, input.questionLimit()).stream().map(MonitoringQuestionRow::id).toList();
            channelIds = selectChannels(mode, input.platformIds()).stream().map(MonitoringChannelRow::id).toList();
        } else {
            if (!"READY".equals(source.status())) throw KnowledgeService.conflict("报告尚未完成");
            // 采集失败也会保留任务，继承报告时仍包含失败的渠道。
            var sourceQuestions = repository.batchQuestionIds(actor.enterpriseId(), brandId, source.batchId());
            channelIds = repository.batchChannelIds(actor.enterpriseId(), brandId, source.batchId());
            questionIds = questions.stream().map(MonitoringQuestionRow::id).filter(sourceQuestions::contains).toList();
        }
        if (questionIds.isEmpty() || channelIds.isEmpty()) {
            throw KnowledgeService.conflict("没有仍启用的问题或渠道");
        }
        return repository.insertPlan(actor.enterpriseId(), brandId, actor.userId(), name, input.sourceReportId(),
                write(questionIds), write(channelIds), input.intervalDays(), now().plusDays(input.intervalDays()), mode);
    }

    @Transactional
    public void changePlan(Viewer actor, long brandId, long id, String status) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);
        if (!EnumCodes.contains(status, MonitoringPlanStatus.values())) {
            throw KnowledgeService.badRequest("无效的计划状态");
        }
        repository.plan(actor.enterpriseId(), brandId, id).orElseThrow(KnowledgeService::notFound);
        repository.updatePlanStatus(actor.enterpriseId(), brandId, id, status);
    }

    public long runNow(Viewer actor, long brandId, long id) {
        LongSupplier execution = transaction.execute(status -> {
            brandAccess.requireEditor(actor);
            brandAccess.lockWritableBrand(actor, brandId);
            return preparePlan(actor.enterpriseId(), brandId, id, actor.userId(), false);
        });
        return execution.getAsLong();
    }

    public List<DueMonitoringPlanRow> duePlans() {
        if (!simulationEnabled && !apiEnabled) return List.of();
        return repository.duePlans(simulationEnabled, apiEnabled);
    }

    public void runDue(DueMonitoringPlanRow due) {
        LongSupplier execution = transaction.execute(status -> repository.lockActiveBrand(due.enterpriseId(), due.brandId())
                ? preparePlan(due.enterpriseId(), due.brandId(), due.id(), due.createdBy(), true) : () -> 0L);
        execution.getAsLong();
    }

    private LongSupplier preparePlan(long enterprise, long brand, long id, long actor, boolean scheduled) {
        StoredMonitoringPlanRow plan = repository.plan(enterprise, brand, id).orElseThrow(KnowledgeService::notFound);
        String mode = plan.collectionMode();
        ensureMode(mode);
        if (!MonitoringPlanStatus.ACTIVE.name().equals(plan.status())) {
            if (scheduled) return () -> 0L;
            throw KnowledgeService.conflict("请先启用计划");
        }
        if (scheduled && plan.nextRunAt().isAfter(now())) return () -> 0L;
        if (API.equals(mode) && repository.hasUnfinishedPlanBatch(enterprise, brand, id)) {
            if (scheduled) return () -> 0L;
            throw KnowledgeService.conflict("该计划已有采集批次在运行");
        }
        var questionIds = read(plan.questionIds());
        var channelIds = read(plan.channelIds());
        var questions = repository.questions(enterprise, brand).stream().filter(q -> questionIds.contains(q.id())).toList();
        var channels = availableChannels(mode).stream().filter(c -> channelIds.contains(c.id())).toList();
        if (questions.isEmpty() || channels.size() != channelIds.size()) {
            if (scheduled) {
                repository.updateNextRun(enterprise, brand, id, now().plusDays(plan.intervalDays()));
                return () -> 0L;
            }
            throw KnowledgeService.conflict("计划中的问题或渠道已停用");
        }
        repository.updateNextRun(enterprise, brand, id, now().plusDays(plan.intervalDays()));
        return prepareRun(enterprise, brand, actor, id, scheduled ? "SCHEDULED" : "MANUAL", questions, channels, mode);
    }

    private LongSupplier prepareRun(long enterprise, long brand, long actor, Long planId, String trigger,
                                    List<MonitoringQuestionRow> questions, List<MonitoringChannelRow> channels, String mode) {
        if (channels.isEmpty()) throw KnowledgeService.conflict("暂无启用的采集渠道");
        if (questions.size() > 100) throw KnowledgeService.conflict("单次最多处理 100 道已启用问题");
        var time = now();
        var platformSnapshot = write(Map.of("mode", mode, "channels", channels));
        long batch = repository.insertBatch(enterprise, brand, planId, trigger, time, platformSnapshot);
        if (SIMULATED.equals(mode)) {
            long report = runSimulation(enterprise, brand, actor, planId, batch, time, questions, channels, platformSnapshot);
            return () -> report;
        }

        // 读取快照并提交事务后才调用外部模型，避免网络等待期间长时间持有品牌或计划锁。
        var inputs = questions.stream().map(question -> new ApiQuestion(question,
                write(repository.activeFacts(enterprise, brand, question.id())))).toList();
        return () -> runApi(enterprise, brand, actor, batch, time, inputs, channels, platformSnapshot);
    }

    private long runSimulation(long enterprise, long brand, long actor, Long planId, long batch, LocalDateTime time,
                               List<MonitoringQuestionRow> questions, List<MonitoringChannelRow> channels,
                               String platformSnapshot) {
        List<Summary> metrics = new ArrayList<>();
        for (MonitoringChannelRow channel : channels) {
            Tally tally = new Tally();
            for (MonitoringQuestionRow question : questions) {
                // 持续计划的真实端渠道对普通题采用 7 天采样间隔；单次诊断不受此限制。
                if (planId != null && "REAL".equals(channel.layer()) && QuestionPriority.GENERAL.name().equals(question.priority())
                        && repository.sampledRecently(enterprise, brand, planId, question.id(), channel.id())) continue;
                sample(enterprise, brand, batch, time, channel, question, tally);
            }
            if (tally.hasSamples()) metrics.add(tally.summary(channel.name(), channel.layer()));
        }
        if (metrics.isEmpty()) throw KnowledgeService.conflict("这一轮没有到期的采集样本");
        return repository.insertReport(enterprise, brand, actor, batch, time, time.plusSeconds(1), SIMULATION_RULE_VERSION,
                platformSnapshot, write(metrics));
    }

    private void sample(long enterprise, long brand, long batch, LocalDateTime time, MonitoringChannelRow channel, MonitoringQuestionRow question, Tally tally) {
        List<MonitoringFactRow> standards = repository.activeFacts(enterprise, brand, question.id());
        String firstFact = standards.isEmpty() ? null : standards.get(0).factContent();
        var sample = SimulatedMonitoring.collect(question.id(), channel.id(), channel.name(), firstFact);
        // 保存本轮的题目、标准答案、事实版本和采集配置，便于内容变更后回查报告依据。
        long result = repository.insertSimulatedResult(enterprise, brand, batch, time, channel, question,
                write(standards), write(Map.of("simulated", true, "channelId", channel.id())),
                sample.answer(), SIMULATION_RULE_VERSION);
        long assessment = repository.insertAssessment(result, SIMULATION_RULE_VERSION, sample.mentioned(), sample.recommended());
        for (MonitoringFactRow standard : standards) {
            repository.insertSimulatedFactCheck(assessment, standard.id(), sample.accurate());
        }
        if (sample.cited()) {
            repository.insertSimulatedCitation(result, sample.valid());
        }
        tally.record(sample, standards.size(), question.category());
    }

    private long runApi(long enterprise, long brand, long actor, long batch, LocalDateTime start,
                        List<ApiQuestion> questions, List<MonitoringChannelRow> channels, String platformSnapshot) {
        List<ApiSummary> summary = new ArrayList<>();
        for (var channel : channels) {
            int succeeded = 0;
            for (var question : questions) {
                var started = now();
                var sample = apiClient.collect(channel.platformCode(), question.question().questionText());
                var finished = now();
                transaction.executeWithoutResult(status -> {
                    if (!repository.lockActiveBrand(enterprise, brand)) throw KnowledgeService.notFound();
                    long task = repository.insertApiTask(enterprise, brand, batch, question.question().id(),
                            channel.id(), started, finished, sample.failure(),
                            Math.max(0, Duration.between(started, finished).toMillis()));
                    if (sample.failure() == null) {
                        long result = repository.insertApiResult(enterprise, brand, task, question.question(), question.facts(),
                                write(Map.of("simulated", false, "channelId", channel.id())), sample.answer(), sample.model(), finished);
                        int sequence = 1;
                        for (var citation : sample.citations()) {
                            repository.insertApiCitation(result, sequence++, citation.url(), citation.snippet());
                        }
                    }
                });
                if (sample.failure() == null) succeeded++;
            }
            int failed = questions.size() - succeeded;
            summary.add(new ApiSummary(channel.name(), channel.layer(), questions.size(), succeeded, failed,
                    failed == 0 ? "SUCCEEDED" : succeeded == 0 ? "FAILED" : "PARTIAL"));
        }
        return transaction.execute(status -> {
            if (!repository.lockActiveBrand(enterprise, brand)) throw KnowledgeService.notFound();
            var end = now();
            repository.finishBatch(enterprise, brand, batch, end);
            return repository.insertReport(enterprise, brand, actor, batch, start, end, API_RULE_VERSION,
                    platformSnapshot, write(summary));
        });
    }

    private String currentMode() {
        if (apiEnabled) return API;
        return simulationEnabled ? SIMULATED : "DISABLED";
    }

    private boolean enabled(String mode) {
        return API.equals(mode) ? apiEnabled : SIMULATED.equals(mode) && simulationEnabled;
    }

    private void ensureMode(String mode) {
        if (!enabled(mode)) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "当前采集模式未启用");
    }

    private List<MonitoringChannelRow> availableChannels(String mode) {
        if (!enabled(mode)) return List.of();
        return repository.channels().stream()
                .filter(c -> SIMULATED.equals(mode) || API.equals(c.layer()) && apiClient.supports(c.platformCode()))
                .toList();
    }

    private List<MonitoringChannelRow> selectChannels(String mode, List<Long> platformIds) {
        if (platformIds == null || platformIds.isEmpty() || platformIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw KnowledgeService.badRequest("请选择至少一个可用平台");
        }
        var requested = new HashSet<>(platformIds);
        var channels = availableChannels(mode).stream().filter(c -> requested.contains(c.platformId())).toList();
        if (channels.stream().map(MonitoringChannelRow::platformId).distinct().count() != requested.size()) {
            throw KnowledgeService.badRequest("所选平台包含不可用渠道");
        }
        return channels;
    }

    private List<MonitoringQuestionRow> limitQuestions(String mode, List<MonitoringQuestionRow> questions, Integer limit) {
        int max = API.equals(mode) ? MAX_API_QUESTIONS : 100;
        int effective = limit == null ? (API.equals(mode) ? 1 : questions.size()) : limit;
        if (limit != null && (limit < 1 || limit > max)) {
            throw KnowledgeService.badRequest("题量须在 1 至 " + max + " 之间");
        }
        return questions.stream().limit(effective).toList();
    }

    private record ApiQuestion(MonitoringQuestionRow question, String facts) {}
    private record ApiSummary(String platform, String layer, int samples, int succeeded, int failed, String status) {}

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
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
