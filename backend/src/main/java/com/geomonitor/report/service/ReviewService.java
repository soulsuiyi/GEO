package com.geomonitor.report.service;

import java.util.*;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.monitoring.repository.projection.MonitoringFactRow;
import com.geomonitor.report.dto.AnalysisResponse;
import com.geomonitor.report.dto.AnalysisResponse.*;
import com.geomonitor.report.dto.ReviewRequest;
import com.geomonitor.report.repository.ReportRepository;
import com.geomonitor.report.repository.ReviewRepository;
import com.geomonitor.report.repository.projection.ReviewTaskRow;
import com.geomonitor.security.service.AuthService.Viewer;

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

    public ReviewService(ReportService reports, ReportRepository evidence, ReviewRepository repository,
                         BrandAccessService brands, ObjectMapper json) {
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
        Map<Long,List<Citation>> citations = new HashMap<>();
        for (var row : evidence.reportCitations(enterprise,brand,batch)) {
            citations.computeIfAbsent(row.resultId(), key -> new ArrayList<>())
                    .add(new Citation(row.sequenceNo(), row.verificationStatus()));
        }
        Map<Long, PlatformAnalysis> platforms = new LinkedHashMap<>();
        List<Review> reviews = new ArrayList<>();
        for (var task : repository.tasks(enterprise,brand,batch,REVIEW_VERSION)) {
            var verdicts = checks.getOrDefault(task.assessmentId(), Map.of());
            var facts = facts(task).stream().map(f -> new Fact(f.id(), f.factContent(),
                    verdicts.getOrDefault(f.id(), "PENDING"))).toList();
            var sources = citations.getOrDefault(task.resultId(), List.of());
            platforms.computeIfAbsent(task.platformId(), key -> new PlatformAnalysis(task.platform()))
                    .add(task, facts, sources);
            if (task.resultId() != null) {
                reviews.add(new Review(task.resultId(),task.mentioned(),task.recommended(),task.reviewer(),
                        task.reviewedAt(),facts,sources));
            }
        }
        return new AnalysisResponse(REVIEW_VERSION, platforms.values().stream().map(PlatformAnalysis::metrics).toList(), reviews);
    }

    // 等待品牌行锁后读取最新判定，避免另一位审核人的提交被旧页面覆盖。
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void save(Viewer actor, long brand, long reportId, long result, ReviewRequest input) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.REVIEWER)) {
            throw AuthService.forbidden();
        }
        brands.lockWritableBrand(actor,brand);
        long batch = apiBatch(actor,brand,reportId);
        long enterprise = actor.enterpriseId();
        var task = repository.tasks(enterprise,brand,batch,REVIEW_VERSION).stream()
                .filter(t -> Objects.equals(t.resultId(),result)).findFirst().orElseThrow(BusinessErrors::notFound);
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
