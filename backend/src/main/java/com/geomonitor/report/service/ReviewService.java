package com.geomonitor.report.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.monitoring.repository.projection.MonitoringFactRow;
import com.geomonitor.report.dto.AnalysisResponse.*;
import com.geomonitor.report.dto.AnalysisResponse;
import com.geomonitor.report.dto.ReviewRequest;
import com.geomonitor.report.dto.ReviewSuggestion;
import com.geomonitor.report.entity.AutoReviewTask;
import com.geomonitor.report.repository.AutoReviewRepository;
import com.geomonitor.report.repository.DraftRepository;
import com.geomonitor.report.repository.ReportRepository;
import com.geomonitor.report.repository.ReviewRepository;
import com.geomonitor.report.repository.projection.ReportCitationRow;
import com.geomonitor.report.repository.projection.ReviewTaskRow;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.security.service.AuthService;

import static com.geomonitor.common.constants.MonitoringConstants.*;

/** 对已完成的真实 API 报告做人工核验。保留原始回答、引用来源和采集汇总。 */
@Service
@Profile("mysql")
public class ReviewService {
    private final ReportService reports;
    private final ReportRepository evidence;
    private final ReviewRepository repository;
    private final BrandAccessService brands;
    private final ObjectMapper json;
    private final SuggestionEngine engine;
    private final AutoReviewRepository jobs;
    private final DraftRepository drafts;
    private final TransactionTemplate transaction;

    public ReviewService(ReportService reports, ReportRepository evidence, ReviewRepository repository,
                         BrandAccessService brands, ObjectMapper json, SuggestionEngine engine,
                         DraftRepository drafts, AutoReviewRepository jobs, PlatformTransactionManager manager) {
        this.jobs = jobs;
        this.engine = engine;
        this.drafts = drafts;
        this.transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.reports = reports;
        this.evidence = evidence;
        this.repository = repository;
        this.brands = brands;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public AnalysisResponse analyze(Viewer actor, long brand, long reportId) {
        long batch = apiBatch(actor, brand, reportId);
        long enterprise = actor.enterpriseId();
        Map<Long, Map<Long,String>> checks = new HashMap<>();
        for (var check : repository.verdicts(enterprise,brand,batch,REVIEW_VERSION)) {
            checks.computeIfAbsent(check.assessmentId(), key -> new HashMap<>())
                    .put(check.revisionId(), check.verdict());
        }
        String name = engine.target(enterprise,brand,brands.brandName(actor,brand));
        Map<Long,ReviewSuggestion> saved = new HashMap<>();
        for (var draft : drafts.completed(enterprise,brand,batch)) {
            try {
                saved.put(draft.resultId(),json.readValue(draft.suggestion(),ReviewSuggestion.class));
            } catch (JsonProcessingException invalid) {
                throw BusinessErrors.conflict("模型建议无法解析");
            }
        }
        Map<Long,List<ReportCitationRow>> original = new HashMap<>();
        Map<Long,List<Citation>> citations = new HashMap<>();
        for (var row : evidence.reportCitations(enterprise,brand,batch)) {
            original.computeIfAbsent(row.resultId(), key -> new ArrayList<>()).add(row);
            citations.computeIfAbsent(row.resultId(), key -> new ArrayList<>())
                    .add(new Citation(row.sequenceNo(), row.verificationStatus()));
        }
        Map<Long, PlatformAnalysis> platforms = new LinkedHashMap<>();
        Map<Long, PlatformAnalysis> preview = new LinkedHashMap<>();
        List<Review> reviews = new ArrayList<>();
        for (var task : repository.tasks(enterprise,brand,batch,REVIEW_VERSION)) {
            var verdicts = checks.getOrDefault(task.assessmentId(), Map.of());
            var snapshot = facts(task);
            var facts = snapshot.stream().map(f -> new Fact(f.id(), f.factContent(),
                    verdicts.getOrDefault(f.id(), "PENDING"))).toList();
            var sources = citations.getOrDefault(task.resultId(), List.of());
            platforms.computeIfAbsent(task.platformId(), key -> new PlatformAnalysis(task.platform()))
                    .add(task, facts, sources);
            var estimate = preview.computeIfAbsent(task.platformId(), key -> new PlatformAnalysis(task.platform()));
            ReviewSuggestion suggestion = saved.get(task.resultId());
            if (task.resultId() != null && task.assessmentId() == null) {
                if (suggestion == null) suggestion = engine.local(name,task.answer(),snapshot,original.getOrDefault(task.resultId(),List.of()));
                addEstimate(estimate,task,suggestion,facts,sources);
            } else {
                // 人工保存后整条回答优先，包括审核员明确保留的待核验项。
                estimate.add(task,facts,sources);
            }
            if (task.resultId() != null) {
                reviews.add(new Review(task.resultId(),task.mentioned(),task.recommended(),task.reviewer(),
                        task.reviewedAt(),facts,sources,suggestion));
            }
        }
        return new AnalysisResponse(REVIEW_VERSION, platforms.values().stream().map(PlatformAnalysis::metrics).toList(), reviews,
                engine.enabled(),name,preview.values().stream().map(PlatformAnalysis::metrics).toList());
    }

    private void addEstimate(PlatformAnalysis estimate, ReviewTaskRow task, ReviewSuggestion suggestion,
                             List<Fact> facts, List<Citation> citations) {
        var checks = facts.stream().map(f -> new Fact(f.id(),f.text(),suggestion.facts().get(f.id()).verdict())).toList();
        var links = citations.stream().map(c -> new Citation(c.sequence(),suggestion.citations().get(c.sequence()).verdict())).toList();
        estimate.add(task,checks,links,suggestion.mentioned(),suggestion.recommended());
    }

    /** 一次请求分析一条原文。前后两次校验权限和判定，调用期间不持有事务。 */
    public void suggest(Viewer actor,long brand,long reportId,long result) {
        suggest(actor,brand,reportId,result,null);
    }

    void suggest(Viewer actor,long brand,long reportId,long result,AutoReviewTask job) {
        String request = UUID.randomUUID().toString();
        var task = transaction.execute(status -> {
            var row = unreviewed(actor,brand,reportId,result);
            if (job!=null && !jobs.valid(job)) throw BusinessErrors.conflict("自动核验授权或租约已失效");
            if (!drafts.reserve(actor.enterpriseId(),brand,result,request,actor.userId())) {
                throw BusinessErrors.conflict("已分析或正在分析");
            }
            return row;
        });
        try {
            long batch = apiBatch(actor,brand,reportId);
            var sources = evidence.reportCitations(actor.enterpriseId(),brand,batch).stream()
                    .filter(c -> c.resultId()==result).toList();
            String target = engine.target(actor.enterpriseId(),brand,brands.brandName(actor,brand));
            var suggestion = engine.model(target,task,facts(task),sources);
            String value = json.writeValueAsString(suggestion);
            transaction.executeWithoutResult(status -> {
                unreviewed(actor,brand,reportId,result);
                if (job!=null && !jobs.valid(job)) throw BusinessErrors.conflict("自动核验授权或租约已失效");
                if (!drafts.complete(actor.enterpriseId(),brand,result,request,value)) {
                    throw BusinessErrors.conflict("分析请求已过期");
                }
                // 建议与任务一起提交，避免写入成功后因进程退出再次调用模型。
                if (job!=null) jobs.finish(job,"SUCCEEDED",null,0);
            });
        } catch (JsonProcessingException error) {
            throw BusinessErrors.conflict("无法保存建议");
        } finally {
            drafts.release(actor.enterpriseId(),brand,result,request);
        }
    }

    private ReviewTaskRow unreviewed(Viewer actor,long brand,long reportId,long result) {
        var task = writableTask(actor,brand,reportId,result);
        if (task.assessmentId()!=null) throw BusinessErrors.conflict("已有人工核验");
        return task;
    }

    private ReviewTaskRow writableTask(Viewer actor,long brand,long reportId,long result) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.REVIEWER)) {
            throw AuthService.forbidden();
        }
        brands.lockWritableBrand(actor,brand);
        long batch = apiBatch(actor,brand,reportId);
        return repository.tasks(actor.enterpriseId(),brand,batch,REVIEW_VERSION,result).stream()
                .findFirst().orElseThrow(BusinessErrors::notFound);
    }

    // 等待品牌行锁后读取最新判定，避免另一位审核人的提交被旧页面覆盖。
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void save(Viewer actor, long brand, long reportId, long result, ReviewRequest input) {
        var task = writableTask(actor,brand,reportId,result);
        long enterprise = actor.enterpriseId();
        long batch = apiBatch(actor,brand,reportId);
        if (!Objects.equals(input.previousReview(),task.reviewedAt())) {
            throw BusinessErrors.conflict("该回答已被核验，请重新加载报告");
        }
        if (input.mentioned() == null || input.recommended() == null || input.recommended() && !input.mentioned()) {
            throw BusinessErrors.badRequest("请核对提及和推荐判定");
        }
        var revisions = facts(task).stream().map(MonitoringFactRow::id).collect(Collectors.toSet());
        var sequences = evidence.reportCitations(enterprise,brand,batch).stream()
                .filter(c -> c.resultId() == result).map(c -> c.sequenceNo()).collect(Collectors.toSet());
        if (input.facts() == null || !input.facts().keySet().equals(revisions)
                || input.facts().containsValue(null) || !List.of("PENDING","CORRECT","INCORRECT","UNDETERMINED").containsAll(input.facts().values())
                || input.citations() == null || !input.citations().keySet().equals(sequences)
                || input.citations().containsValue(null) || !List.of("PENDING","VALID","INVALID").containsAll(input.citations().values())) {
            throw BusinessErrors.badRequest("核验内容与原始证据不匹配");
        }
        for (long revision : revisions) {
            if (!repository.ownsRevision(enterprise,brand,revision)) throw BusinessErrors.notFound();
        }
        repository.save(enterprise,brand,actor.userId(),result,REVIEW_VERSION,input);
    }

    private long apiBatch(Viewer actor,long brand,long reportId) {
        var report = reports.report(actor,brand,reportId);
        if (!API_RULE_VERSION.equals(report.ruleVersion())) throw BusinessErrors.badRequest("仅支持真实 API 报告");
        return report.batchId();
    }

    private List<MonitoringFactRow> facts(ReviewTaskRow task) {
        try {
            return Arrays.asList(json.readValue(task.factSnapshot(), MonitoringFactRow[].class));
        } catch (JsonProcessingException invalid) {
            throw BusinessErrors.conflict("事实快照无法解析，请核对原始批次");
        }
    }
}
