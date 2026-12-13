package com.geomonitor.monitoring.controller;

import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.dto.PageResponse;
import com.geomonitor.monitoring.dto.CreateDiagnosisRequest;
import com.geomonitor.monitoring.dto.CreateMonitoringPlanRequest;
import com.geomonitor.monitoring.dto.DiagnosisOptionsResponse;
import com.geomonitor.monitoring.dto.MonitoringPlanResponse;
import com.geomonitor.monitoring.service.DiagnosisService;
import com.geomonitor.monitoring.service.MonitoringService;
import com.geomonitor.report.dto.ChannelComparisonResponse;
import com.geomonitor.report.dto.CreateGapRequest;
import com.geomonitor.report.dto.DiagnosisReportResponse;
import com.geomonitor.report.dto.MonitoringFailureResponse;
import com.geomonitor.report.dto.MonitoringGapResponse;
import com.geomonitor.report.dto.MonitoringResultResponse;
import com.geomonitor.report.dto.MonitoringTrendResponse;
import com.geomonitor.report.service.ChannelComparisonService;
import com.geomonitor.report.service.ReportService;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.tenant.dto.StatusRequest;

@RestController
@RequestMapping("/api/v1/brands/{brandId}/monitoring")
@Profile("mysql")
public class MonitoringController {
    private final AuthService auth;
    private final DiagnosisService diagnosis;
    private final MonitoringService monitoring;
    private final ChannelComparisonService comparisons;
    private final ReportService reports;

    public MonitoringController(AuthService auth, MonitoringService monitoring, ChannelComparisonService comparisons,
                                ReportService reports, DiagnosisService diagnosis) {
        this.diagnosis = diagnosis;
        this.reports = reports;
        this.auth = auth;
        this.monitoring = monitoring;
        this.comparisons = comparisons;
    }

    @PostMapping("/diagnoses")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> diagnose(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                      @RequestBody CreateDiagnosisRequest input) {
        return Map.of("reportId", diagnosis.diagnose(auth.current(jwt), brandId, input));
    }

    @GetMapping("/diagnosis-options")
    public DiagnosisOptionsResponse options(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId) {
        return diagnosis.options(auth.current(jwt), brandId);
    }

    @GetMapping("/reports/{id}/failures")
    public List<MonitoringFailureResponse> failures(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                                    @PathVariable long id) {
        return MonitoringFailureResponse.from(reports.failures(auth.current(jwt), brandId, id));
    }

    @GetMapping("/reports")
    public List<DiagnosisReportResponse> reports(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId) {
        return reports.reports(auth.current(jwt), brandId).stream().map(DiagnosisReportResponse::from).toList();
    }

    @GetMapping("/reports/page")
    public PageResponse<DiagnosisReportResponse> reportPage(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
            @RequestParam(name = "monitoring", defaultValue = "false") boolean planReports,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        var request = new PageRequest(page, size);
        return PageResponse.from(reports.reportPage(auth.current(jwt), brandId, planReports, request),
                request, DiagnosisReportResponse::from);
    }

    @GetMapping("/reports/{id}")
    public DiagnosisReportResponse report(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id) {
        return DiagnosisReportResponse.from(reports.report(auth.current(jwt), brandId, id));
    }

    @GetMapping("/reports/{id}/results")
    public List<MonitoringResultResponse> results(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id) {
        var report = reports.results(auth.current(jwt), brandId, id);
        return report.rows().stream().map(row -> MonitoringResultResponse.from(
                row, report.citations().getOrDefault(row.id(), List.of()))).toList();
    }

    @GetMapping("/reports/{id}/channel-comparison")
    public ChannelComparisonResponse compare(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                             @PathVariable long id, @RequestParam long webBatchId) {
        return comparisons.compare(auth.current(jwt), brandId, id, webBatchId);
    }

    @GetMapping("/trends")
    public List<MonitoringTrendResponse> trends(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId) {
        return reports.trends(auth.current(jwt), brandId).stream().map(MonitoringTrendResponse::from).toList();
    }

    @GetMapping("/reports/{id}/gaps")
    public List<MonitoringGapResponse> gaps(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id) {
        return reports.gaps(auth.current(jwt), brandId, id).stream().map(MonitoringGapResponse::from).toList();
    }

    @PostMapping("/reports/{id}/gaps")
    @ResponseStatus(HttpStatus.CREATED)
    public void addGap(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id,
                       @RequestBody CreateGapRequest input) {
        reports.addGap(auth.current(jwt), brandId, id, input);
    }

    @GetMapping("/plans")
    public List<MonitoringPlanResponse> plans(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId) {
        return monitoring.plans(auth.current(jwt), brandId).stream().map(MonitoringPlanResponse::from).toList();
    }

    @PostMapping("/plans")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> createPlan(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @RequestBody CreateMonitoringPlanRequest input) {
        return Map.of("id", monitoring.createPlan(auth.current(jwt), brandId, input));
    }

    @PatchMapping("/plans/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void status(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id,
                       @RequestBody StatusRequest input) {
        monitoring.changePlan(auth.current(jwt), brandId, id, input.status());
    }

    @PostMapping("/plans/{id}/runs")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> run(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id) {
        return Map.of("reportId", monitoring.runNow(auth.current(jwt), brandId, id));
    }
}
