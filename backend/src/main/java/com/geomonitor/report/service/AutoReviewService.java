package com.geomonitor.report.service;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.brand.service.BrandAccessService;
import com.geomonitor.common.constants.ModelFailureCodes;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.exception.BusinessErrors;
import com.geomonitor.report.dto.AutoReviewResponse;
import com.geomonitor.report.entity.AutoReviewTask;
import com.geomonitor.report.repository.AutoReviewRepository;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;
import com.geomonitor.tenant.repository.TenantRepository;

/** 自动核验以授权管理员的有效成员关系为准，不沿用采集发起人的权限。 */
@Service
@Profile("mysql")
public class AutoReviewService {
    private final AutoReviewRepository tasks;
    private final BrandAccessService brands;
    private final TenantRepository tenants;
    private final ReviewService reviews;
    private final ReportService reports;
    private final SuggestionEngine engine;
    private final TransactionTemplate transaction;
    private final int retries;

    public AutoReviewService(AutoReviewRepository tasks, BrandAccessService brands, TenantRepository tenants,
                             ReviewService reviews, ReportService reports, SuggestionEngine engine,
                             PlatformTransactionManager manager, @Value("${GEO_AUTO_REVIEW_RETRIES:2}") int retries) {
        this.tasks = tasks;
        this.brands = brands;
        this.tenants = tenants;
        this.reviews = reviews;
        this.reports = reports;
        this.engine = engine;
        this.transaction = new TransactionTemplate(manager);
        if (retries<0 || retries>3) throw new IllegalArgumentException("GEO_AUTO_REVIEW_RETRIES must be 0..3");
        this.retries = retries;
    }

    public AutoReviewResponse status(Viewer actor,long brand) {
        brands.requireBrand(actor,brand);
        return new AutoReviewResponse(tasks.authorization(actor.enterpriseId(),brand).isPresent(),engine.enabled());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void configure(Viewer actor,long brand,Boolean enabled) {
        if (!EnterpriseRole.ENTERPRISE_ADMIN.name().equals(actor.role())) throw AuthService.forbidden();
        brands.lockWritableBrand(actor,brand);
        if (enabled==null) throw BusinessErrors.badRequest("请指定开关状态");
        if (enabled && !engine.enabled()) throw BusinessErrors.conflict("请先启用核验模型");
        var current = tasks.authorization(actor.enterpriseId(),brand);
        if (enabled && current.isPresent() && current.get().authorizedBy()==actor.userId()) return;
        tasks.configure(actor.enterpriseId(),brand,actor.userId(),enabled);
        tenants.audit(actor.enterpriseId(),brand,actor.userId(),enabled ? "ENABLE" : "DISABLE",
                "AUTO_REVIEW",brand,UUID.randomUUID().toString());
    }

    public List<AutoReviewResponse.Task> list(Viewer actor,long brand,long report) {
        reports.report(actor,brand,report);
        return tasks.list(actor.enterpriseId(),brand,report).stream().map(AutoReviewResponse.Task::from).toList();
    }

    /** 一次只领一条，领取事务结束后才发请求。进程退出后到期的租约仍消耗一次预算。 */
    public void executeNext() {
        var job = transaction.execute(status -> {
            var due = tasks.due().orElse(null);
            if (due==null) return null;
            if ("RUNNING".equals(due.status()) && due.attempts()>retries) {
                tasks.finish(due,"FAILED","LEASE_EXPIRED",0);
                return null;
            }
            return tasks.claim(due.resultId(),UUID.randomUUID().toString());
        });
        if (job==null) return;
        var actor = new Viewer(job.authorizedBy(),job.enterpriseId(),EnterpriseRole.ENTERPRISE_ADMIN.name(),0);
        try {
            reviews.suggest(actor,job.brandId(),job.reportId(),job.resultId(),job);
        } catch (ReviewProviderException failure) {
            if (ModelFailureCodes.RETRYABLE.contains(failure.code) && job.attempts()<=retries) {
                int delay = 2 << (job.attempts()-1);
                if (failure.retryAfter!=null) delay = (int)Math.max(delay,Math.min(86400L,failure.retryAfter));
                tasks.finish(job,"RETRY_WAIT",failure.code,delay);
            } else {
                tasks.finish(job,"FAILED",failure.code,0);
            }
        } catch (ResponseStatusException failure) {
            switch (failure.getStatusCode().value()) {
                case 403,404 -> tasks.finish(job,"SKIPPED","ACCESS_REVOKED",0);
                case 409 -> tasks.finish(job,"SKIPPED","REVIEW_CONFLICT",0);
                case 503 -> tasks.finish(job,"SKIPPED","MODEL_DISABLED",0);
                case 413 -> tasks.finish(job,"FAILED","INPUT_TOO_LONG",0);
                default -> tasks.finish(job,"FAILED","INVALID_EVIDENCE",0);
            }
        }
    }
}
