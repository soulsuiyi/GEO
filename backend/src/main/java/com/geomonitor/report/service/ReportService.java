package com.geomonitor.report.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.GapType;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.common.repository.projection.PageRows;
import com.geomonitor.report.dto.CreateGapRequest;
import com.geomonitor.report.entity.MonitoringGap;
import com.geomonitor.report.repository.ReportRepository;
import com.geomonitor.report.repository.projection.DiagnosisReportRow;
import com.geomonitor.report.repository.projection.MonitoringFailureRow;
import com.geomonitor.report.repository.projection.MonitoringResultRow;
import com.geomonitor.report.repository.projection.MonitoringTrendRow;
import com.geomonitor.report.repository.projection.ReportCitationRow;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;

import static com.geomonitor.common.constants.MonitoringConstants.API_RULE_VERSION;
import static com.geomonitor.common.constants.MonitoringConstants.REVIEW_VERSION;
import static com.geomonitor.common.constants.MonitoringConstants.SIMULATION_RULE_VERSION;

/** 报告查询、证据回查及缺口登记，统一校验报告归属。 */
@Service
@Profile("mysql")
public class ReportService {
    private final ReportRepository repository;
    private final BrandAccessService brandAccess;

    public ReportService(ReportRepository repository,
                         BrandAccessService brandAccess) {
        this.repository = repository;
        this.brandAccess = brandAccess;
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
        return repository.report(actor.enterpriseId(), brandId, id).orElseThrow(BusinessErrors::notFound);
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
        var rows = new java.util.ArrayList<>(repository.apiTrends(actor.enterpriseId(),brandId,API_RULE_VERSION,REVIEW_VERSION));
        rows.addAll(repository.trends(actor.enterpriseId(), brandId, SIMULATION_RULE_VERSION));
        return rows;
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
            throw BusinessErrors.badRequest("无效的缺口分类");
        }
        String description = AuthService.required(input.description(), 4000,"请填写缺口说明");
        String evidence = AuthService.required(input.evidenceExcerpt(), 4000,"请填写证据摘录");
        String answer = repository.answer(actor.enterpriseId(), brandId, report.batchId(), input.resultId())
                .orElseThrow(BusinessErrors::notFound);
        if (!answer.contains(evidence)) throw BusinessErrors.badRequest("证据摘录须来自该回答原文");
        repository.insertGap(input.resultId(), input.gapType(), description, evidence, actor.userId());
    }
}
