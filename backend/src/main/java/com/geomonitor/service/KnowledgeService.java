package com.geomonitor.service;

import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.common.enums.KnowledgeRevisionStatus;
import com.geomonitor.dto.FactRequest;
import com.geomonitor.dto.ReviewFactRequest;
import com.geomonitor.dto.PageRequest;
import com.geomonitor.entity.KnowledgeRevision;
import com.geomonitor.repository.KnowledgeRepository;
import com.geomonitor.repository.projection.KnowledgeFactRow;
import com.geomonitor.repository.projection.KnowledgeReviewRow;
import com.geomonitor.repository.projection.PageRows;
import com.geomonitor.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class KnowledgeService {
    private final KnowledgeRepository repository;
    private final BrandAccessService brandAccess;

    public KnowledgeService(KnowledgeRepository repository, BrandAccessService brandAccess) {
        this.repository = repository;
        this.brandAccess = brandAccess;
    }

    public List<KnowledgeFactRow> list(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        return repository.list(actor.enterpriseId(), brandId);
    }

    @Transactional(readOnly = true)
    public PageRows<KnowledgeFactRow> page(Viewer actor, long brandId, boolean overview, PageRequest page) {
        brandAccess.requireBrand(actor, brandId);
        return repository.page(actor.enterpriseId(), brandId, overview, page);
    }

    public List<KnowledgeFactRow> overview(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor, brandId);
        return repository.overview(actor.enterpriseId(), brandId);
    }

    public List<KnowledgeRevision> revisions(Viewer actor, long brandId, long factId) {
        brandAccess.requireBrand(actor, brandId);
        fact(actor, brandId, factId, false);
        return repository.revisions(factId);
    }

    public List<KnowledgeReviewRow> reviews(Viewer actor, long brandId, long factId) {
        brandAccess.requireBrand(actor, brandId);
        fact(actor, brandId, factId, false);
        return repository.reviews(factId);
    }

    @Transactional
    public long create(Viewer actor, long brandId, FactRequest input) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);

        long factId = repository.insertFact(actor.enterpriseId(), brandId, actor.userId());
        insertRevision(actor, factId, 1, input);
        audit(actor, brandId, "CREATE", factId);
        return factId;
    }

    @Transactional
    public long revise(Viewer actor, long brandId, long factId, FactRequest input) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);
        fact(actor, brandId, factId, true);
        // 同一事实只允许一个草稿或待审核版本，已有生效版本可以继续供业务使用。
        KnowledgeRevision latest = repository.latestRevision(factId);
        if (KnowledgeRevisionStatus.DRAFT.name().equals(latest.status()) || KnowledgeRevisionStatus.PENDING.name().equals(latest.status())) {
            throw conflict("当前事实已有草稿或待审核版本");
        }
        long id = insertRevision(actor, factId, latest.revisionNo()+1, input);
        audit(actor, brandId, "REVISE", factId);
        return id;
    }

    @Transactional
    public void submit(Viewer actor, long brandId, long factId, long revisionId, FactRequest input) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor, brandId);
        fact(actor, brandId, factId, true);
        if (input != null) {
            input = validateFact(input);
            repository.updateDraft(factId, revisionId, input.factContent(), input.evidenceUrl(), input.effectiveAt(), input.expiresAt());
        }
        // 用带草稿状态条件的更新完成送审，只有实际发生状态迁移才记审计。
        if (repository.submit(factId, revisionId)!=1) {
            throw conflict("只有草稿版本可以送审");
        }
        audit(actor, brandId, "SUBMIT", factId);
    }

    @Transactional
    public void review(Viewer actor, long brandId, long factId, long revisionId, ReviewFactRequest input) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.REVIEWER)) {
            throw AuthService.forbidden();
        }
        if (!KnowledgeRevisionStatus.APPROVED.name().equals(input.decision()) && !KnowledgeRevisionStatus.REJECTED.name().equals(input.decision())) {
            throw badRequest("审核结论无效");
        }
        String reason = input.reason() == null ? null : input.reason().strip();
        if (reason != null && reason.length()>1000 || KnowledgeRevisionStatus.REJECTED.name().equals(input.decision()) && (reason==null || reason.isBlank())) {
            throw badRequest("驳回时填写原因，最多 1000 个字符");
        }
        brandAccess.lockWritableBrand(actor,brandId);
        fact(actor,brandId,factId,true);
        if (repository.decide(factId, revisionId, input.decision())!=1) {
            throw conflict("仅待审核版本可以审批");
        }
        repository.insertReview(revisionId, actor.userId(), input.decision(), reason);
        // 通过后更新品牌事实的版本指针；实际使用时仍按生效和失效时间筛选。
        if (KnowledgeRevisionStatus.APPROVED.name().equals(input.decision())) {
            repository.activateRevision(actor.enterpriseId(), brandId, factId, revisionId);
        }
        audit(actor,brandId,input.decision(),factId);
    }

    private void fact(Viewer actor, long brandId, long factId, boolean lock) {
        repository.fact(actor.enterpriseId(), brandId, factId, lock).orElseThrow(KnowledgeService::notFound);
    }

    private long insertRevision(Viewer actor, long factId, int number, FactRequest input) {

        input = validateFact(input);
        return repository.insertRevision(factId, number, actor.userId(), input.factContent(), input.evidenceUrl(), input.effectiveAt(), input.expiresAt());
    }

    private FactRequest validateFact(FactRequest input) {
        String text = AuthService.required(input.factContent(), 12000, "请输入事实，最多 12000 个字符");
        String url = input.evidenceUrl()==null || input.evidenceUrl().isBlank() ? null : input.evidenceUrl().strip();
        if (url!=null && (url.length()>2048 || !(url.startsWith("https://") || url.startsWith("http://")))) {
            throw badRequest("证据链接须为 HTTP 或 HTTPS 地址");
        }
        if (input.effectiveAt()!=null && input.expiresAt()!=null && !input.expiresAt().isAfter(input.effectiveAt())) {
            throw badRequest("失效时间须晚于生效时间");
        }
        return new FactRequest(text, url, input.effectiveAt(), input.expiresAt());
    }

    private void audit(Viewer actor, long brandId, String action, long id) {
        repository.audit(actor.enterpriseId(), brandId, actor.userId(), action, id, UUID.randomUUID().toString());
    }

    static ResponseStatusException badRequest(String text) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,text);
    }

    static ResponseStatusException conflict(String text) {
        return new ResponseStatusException(HttpStatus.CONFLICT,text);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,"记录不存在");
    }
}
