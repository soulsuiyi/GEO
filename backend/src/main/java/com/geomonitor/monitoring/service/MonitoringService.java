package com.geomonitor.monitoring.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.collection.strategy.CollectionStrategy;
import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.MonitoringPlanStatus;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.monitoring.dto.RunResponse;
import com.geomonitor.monitoring.dto.CreateMonitoringPlanRequest;
import com.geomonitor.monitoring.entity.MonitoringPlan;
import com.geomonitor.monitoring.repository.MonitoringRepository;
import com.geomonitor.monitoring.repository.projection.DueMonitoringPlanRow;
import com.geomonitor.monitoring.repository.projection.MonitoringChannelRow;
import com.geomonitor.monitoring.repository.projection.MonitoringQuestionRow;
import com.geomonitor.monitoring.repository.projection.StoredMonitoringPlanRow;
import com.geomonitor.report.repository.ReportRepository;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

/** 持续监控计划的创建、启停和定时或手动执行。 */
@Service
@Profile("mysql")
public class MonitoringService {
    private static final TypeReference<List<Long>> IDS = new TypeReference<>() {};
    private final MonitoringRepository repository;
    private final ObjectMapper json;
    private final BrandAccessService brandAccess;
    private final TenantRepository tenants;
    private final MonitoringSelection selection;
    private final TransactionTemplate transaction;
    private final ReportRepository reports;
    private final BatchExecutionService batches;

    public MonitoringService(MonitoringRepository repository, ObjectMapper json, BrandAccessService brandAccess,
                             TenantRepository tenants,
                             MonitoringSelection selection, PlatformTransactionManager transactionManager,
                             ReportRepository reports,
                             BatchExecutionService batches) {
        this.batches = batches;
        this.reports = reports;
        this.repository = repository;
        this.json = json;
        this.brandAccess = brandAccess;
        this.tenants = tenants;
        this.selection = selection;
        this.transaction = new TransactionTemplate(transactionManager);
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
            throw BusinessErrors.badRequest("执行间隔须为 1 至 30 天");
        }
        String name = AuthService.required(input.name(), 150, "请输入计划名称");
        var source = input.sourceReportId() == null ? null
                : reports.report(actor.enterpriseId(), brandId, input.sourceReportId()).orElseThrow(BusinessErrors::notFound);
        // 由历史报告建计划时按原口径找回采集模式，避免受当前默认模式影响。
        CollectionStrategy strategy = source == null ? selection.currentStrategy() : selection.forReport(source.ruleVersion());
        List<Long> questionIds;
        List<Long> channelIds;
        if (source == null) {
            questionIds = selection.limitQuestions(strategy, repository.questions(actor.enterpriseId(), brandId), input.questionLimit())
                    .stream().map(MonitoringQuestionRow::id).toList();
            channelIds = selection.selectChannels(strategy, input.platformIds()).stream().map(MonitoringChannelRow::id).toList();
        } else {
            if (!"READY".equals(source.status())) throw BusinessErrors.conflict("报告尚未完成");
            // 采集失败也会保留任务，继承报告时仍包含失败的渠道。
            var sourceQuestions = repository.batchQuestionIds(actor.enterpriseId(), brandId, source.batchId());
            channelIds = repository.batchChannelIds(actor.enterpriseId(), brandId, source.batchId());
            questionIds = sourceQuestions.isEmpty() ? List.of()
                    : repository.selectedQuestions(actor.enterpriseId(), brandId, sourceQuestions)
                            .stream().map(MonitoringQuestionRow::id).toList();
            if (questionIds.size() != sourceQuestions.size()) {
                throw BusinessErrors.conflict("原报告中的问题已停用，请重新选择题集");
            }
        }
        if (questionIds.isEmpty() || channelIds.isEmpty()) {
            throw BusinessErrors.conflict("没有仍启用的问题或渠道");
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
            throw BusinessErrors.badRequest("无效的计划状态");
        }
        var current = repository.plan(actor.enterpriseId(), brandId, id).orElseThrow(BusinessErrors::notFound);
        if (status.equals(current.status())) return;
        repository.updatePlanStatus(actor.enterpriseId(), brandId, id, status);
        auditPlan(actor, brandId, id, MonitoringPlanStatus.ACTIVE.name().equals(status) ? "RESUME" : "PAUSE");
    }

    public RunResponse runNow(Viewer actor, long brandId, long id) {
        return transaction.execute(status -> {
            brandAccess.requireEditor(actor);
            brandAccess.lockWritableBrand(actor, brandId);
            var run = preparePlan(actor.enterpriseId(), brandId, id, actor.userId(), null);
            // 审计记录手动启动已受理。各采集样本的成功或失败仍由任务与报告记录。
            auditPlan(actor, brandId, id, "RUN");
            return run;
        });
    }

    private void auditPlan(Viewer actor, long brand, long plan, String action) {
        tenants.audit(actor.enterpriseId(), brand, actor.userId(), action, "MONITOR_PLAN", plan, UUID.randomUUID().toString());
    }

    public List<DueMonitoringPlanRow> duePlans() {
        var enabledModes = selection.enabledModes();
        return enabledModes.isEmpty() ? List.of() : repository.duePlans(enabledModes);
    }

    public void runDue(DueMonitoringPlanRow due) {
        transaction.execute(status -> repository.lockActiveBrand(due.enterpriseId(), due.brandId())
                ? preparePlan(due.enterpriseId(), due.brandId(), due.id(), due.createdBy(), due.nextRunAt()) : null);
    }

    public void runQueuedPlan(long enterprise, long brand, long id, LocalDateTime dueAt) {
        repository.queuedPlan(enterprise, brand, id, dueAt).ifPresent(this::runDue);
    }

    private RunResponse preparePlan(long enterprise, long brand, long id, long actor, LocalDateTime dueAt) {
        boolean scheduled = dueAt != null;
        StoredMonitoringPlanRow plan = repository.plan(enterprise, brand, id).orElseThrow(BusinessErrors::notFound);
        if (!MonitoringPlanStatus.ACTIVE.name().equals(plan.status())) {
            if (scheduled) return null;
            throw BusinessErrors.conflict("请先启用计划");
        }
        // 取得计划行锁后复核到期时间，防止多个调度实例执行同一轮。
        if (scheduled && (!dueAt.equals(plan.nextRunAt()) || plan.nextRunAt().isAfter(now()))) return null;
        var matchingStrategy = selection.forMode(plan.collectionMode());
        if (scheduled && matchingStrategy.isEmpty()) return null;
        CollectionStrategy strategy = matchingStrategy.orElseThrow(MonitoringSelection::modeUnavailable);
        if (strategy.external() && repository.hasUnfinishedPlanBatch(enterprise, brand, id)) {
            if (scheduled) return null;
            throw BusinessErrors.conflict("该计划已有采集批次在运行");
        }
        var questionIds = read(plan.questionIds());
        var channelIds = read(plan.channelIds());
        // 按计划保存的题目 ID 读取，避免题库扩大后受普通候选列表的题量上限影响。
        var questions = questionIds.isEmpty() ? List.<MonitoringQuestionRow>of()
                : repository.selectedQuestions(enterprise, brand, questionIds);
        var channels = selection.availableChannels(strategy).stream().filter(c -> channelIds.contains(c.id())).toList();
        if (questions.isEmpty() || questions.size() != questionIds.size() || channels.size() != channelIds.size()) {
            if (scheduled) {
                repository.updateNextRun(enterprise, brand, id, now().plusDays(plan.intervalDays()));
                return null;
            }
            throw BusinessErrors.conflict("计划中的问题或渠道已停用");
        }
        repository.updateNextRun(enterprise, brand, id, now().plusDays(plan.intervalDays()));
        return batches.prepareRun(enterprise, brand, actor, id, scheduled ? "SCHEDULED" : "MANUAL", questions, channels, strategy, null);
    }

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
