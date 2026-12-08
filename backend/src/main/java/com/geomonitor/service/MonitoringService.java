package com.geomonitor.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.GapType;
import com.geomonitor.common.enums.MonitoringPlanStatus;
import com.geomonitor.common.enums.QuestionPriority;
import com.geomonitor.dto.CreateGapRequest;
import com.geomonitor.dto.CreateMonitoringPlanRequest;
import com.geomonitor.entity.MonitoringGap;
import com.geomonitor.entity.MonitoringPlan;
import com.geomonitor.repository.MonitoringRepository;
import com.geomonitor.repository.projection.DiagnosisReportRow;
import com.geomonitor.repository.projection.DueMonitoringPlanRow;
import com.geomonitor.repository.projection.MonitoringChannelRow;
import com.geomonitor.repository.projection.MonitoringFactRow;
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
    private final boolean simulationEnabled;

    public MonitoringService(MonitoringRepository repository, ObjectMapper json, BrandAccessService brandAccess,
                             @Value("${GEO_SIMULATION_ENABLED:false}") boolean simulationEnabled) {
        this.repository = repository;
        this.json = json;
        this.brandAccess = brandAccess;
        this.simulationEnabled = simulationEnabled;
    }

    @Transactional
    public long diagnose(Viewer actor, long brandId) {
        ensureSimulation();
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);
        List<MonitoringQuestionRow> questions = repository.questions(actor.enterpriseId(), brandId);
        if (questions.isEmpty()) {
            throw KnowledgeService.conflict("请先确认并启用至少一个监测问题");
        }
        return run(actor.enterpriseId(), brandId, actor.userId(), null,"MANUAL", questions, repository.channels());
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
        ensureSimulation();
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);
        if (input.intervalDays() < 1 || input.intervalDays() > 30) {
            throw KnowledgeService.badRequest("执行间隔须为 1 至 30 天");
        }
        String name = AuthService.required(input.name(), 150,"请输入计划名称");
        var questionIds = repository.questions(actor.enterpriseId(), brandId).stream().map(MonitoringQuestionRow::id).toList();
        var channelIds = repository.channels().stream().map(MonitoringChannelRow::id).toList();
        if (input.sourceReportId() != null) {
            DiagnosisReportRow source = repository.report(actor.enterpriseId(), brandId, input.sourceReportId()).orElseThrow(KnowledgeService::notFound);
            if (!"READY".equals(source.status())) {
                throw KnowledgeService.conflict("报告尚未完成");
            }
            // 由诊断报告建计划时沿用原题集和渠道，仅保留当前仍启用的部分。
            var sourceQuestions = repository.batchQuestionIds(actor.enterpriseId(), brandId, source.batchId());
            var sourceChannels = repository.batchChannelIds(actor.enterpriseId(), brandId, source.batchId());
            questionIds = questionIds.stream().filter(sourceQuestions::contains).toList();
            channelIds = channelIds.stream().filter(sourceChannels::contains).toList();
        }
        if (questionIds.isEmpty() || channelIds.isEmpty()) {
            throw KnowledgeService.conflict("没有仍启用的问题或渠道");
        }
        return repository.insertPlan(actor.enterpriseId(), brandId, actor.userId(), name, input.sourceReportId(),
                write(questionIds), write(channelIds), input.intervalDays(), now().plusDays(input.intervalDays()));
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

    @Transactional
    public long runNow(Viewer actor, long brandId, long id) {
        ensureSimulation();
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);
        return runPlan(actor.enterpriseId(), brandId, id, actor.userId(), false);
    }

    public List<DueMonitoringPlanRow> duePlans() {
        if (!simulationEnabled) return List.of();
        return repository.duePlans();
    }

    @Transactional
    public void runDue(DueMonitoringPlanRow due) {
        ensureSimulation();
        if (repository.lockActiveBrand(due.enterpriseId(), due.brandId())) {
            runPlan(due.enterpriseId(), due.brandId(), due.id(), due.createdBy(), true);
        }
    }

    private long runPlan(long enterprise, long brand, long id, long actor, boolean scheduled) {
        StoredMonitoringPlanRow plan = repository.plan(enterprise, brand, id).orElseThrow(KnowledgeService::notFound);
        if (!MonitoringPlanStatus.ACTIVE.name().equals(plan.status())) {
            if (scheduled) return 0;
            throw KnowledgeService.conflict("请先启用计划");
        }
        // 取得计划行锁后再次检查到期时间，避免多个调度实例重复运行同一轮。
        if (scheduled && plan.nextRunAt().isAfter(now())) return 0;
        var questionIds = read(plan.questionIds());
        var channelIds = read(plan.channelIds());
        List<MonitoringQuestionRow> questions = repository.questions(enterprise, brand).stream().filter(q->questionIds.contains(q.id())).toList();
        List<MonitoringChannelRow> channels = repository.channels().stream().filter(c->channelIds.contains(c.id())).toList();
        repository.updateNextRun(enterprise, brand, id, now().plusDays(plan.intervalDays()));
        if (questions.isEmpty() || channels.isEmpty()) {
            if (scheduled) return 0;
            throw KnowledgeService.conflict("计划中的问题或渠道均已停用");
        }
        return run(enterprise, brand, actor, id, scheduled?"SCHEDULED":"MANUAL", questions, channels);
    }

    private long run(long enterprise, long brand, long actor, Long planId, String trigger,
                     List<MonitoringQuestionRow> questions, List<MonitoringChannelRow> channels) {
        if (channels.isEmpty()) throw KnowledgeService.conflict("暂无启用的采集渠道");
        if (questions.size() > 100) throw KnowledgeService.conflict("模拟联调单次最多处理 100 道已启用问题");
        LocalDateTime time = now();
        long batch = repository.insertBatch(enterprise, brand, planId, trigger, time);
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
        return repository.insertReport(enterprise, brand, actor, batch, time, SIMULATION_RULE_VERSION,
                write(Map.of("simulated", true, "channels", metrics.size())), write(metrics));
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

    private void ensureSimulation() {
        if (!simulationEnabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"当前未开启模拟采集");
        }
    }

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
