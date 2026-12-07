package com.geomonitor.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class KnowledgeService {
    private final JdbcClient db;

    public KnowledgeService(JdbcClient db) {
        this.db = db;
    }

    public List<Fact> list(Viewer actor, long brandId) {
        requireBrand(actor, brandId);
        return db.sql("""
                SELECT k.id, k.active_revision_id, r.id AS revision_id, r.revision_no, r.fact_content,
                       r.evidence_url, r.effective_at, r.expires_at, r.status
                FROM brand_knowledge k
                JOIN knowledge_revision r ON r.knowledge_id=k.id
                WHERE k.enterprise_id=? AND k.brand_id=?
                AND r.revision_no=(SELECT MAX(x.revision_no) FROM knowledge_revision x WHERE x.knowledge_id=k.id)
                ORDER BY k.id DESC
                """).params(actor.enterpriseId(), brandId).query(Fact.class).list();
    }

    public List<Fact> overview(Viewer actor, long brandId) {
        requireBrand(actor, brandId);
        return db.sql("""
                SELECT k.id, k.active_revision_id, r.id AS revision_id, r.revision_no, r.fact_content,
                       r.evidence_url, r.effective_at, r.expires_at, r.status
                FROM brand_knowledge k JOIN knowledge_revision r ON r.knowledge_id=k.id
                WHERE k.enterprise_id=? AND k.brand_id=? AND r.status='APPROVED'
                AND (r.effective_at IS NULL OR r.effective_at<=UTC_TIMESTAMP(6))
                AND r.revision_no=(SELECT MAX(x.revision_no) FROM knowledge_revision x
                    WHERE x.knowledge_id=k.id AND x.status='APPROVED'
                    AND (x.effective_at IS NULL OR x.effective_at<=UTC_TIMESTAMP(6)))
                AND (r.expires_at IS NULL OR r.expires_at>UTC_TIMESTAMP(6))
                ORDER BY k.id DESC
                """).params(actor.enterpriseId(), brandId).query(Fact.class).list();
    }

    public List<Revision> revisions(Viewer actor, long brandId, long factId) {
        requireBrand(actor, brandId);
        fact(actor, brandId, factId, false);
        return db.sql("""
                SELECT id,revision_no,fact_content,evidence_url,effective_at,expires_at,status,created_by,created_at
                FROM knowledge_revision WHERE knowledge_id=? ORDER BY revision_no DESC
                """).param(factId).query(Revision.class).list();
    }

    public List<Review> reviews(Viewer actor, long brandId, long factId) {
        requireBrand(actor, brandId);
        fact(actor, brandId, factId, false);
        return db.sql("""
                SELECT kr.revision_id,kr.reviewer_id,kr.decision,kr.reason,kr.reviewed_at
                FROM knowledge_review kr JOIN knowledge_revision r ON r.id=kr.revision_id
                WHERE r.knowledge_id=? ORDER BY kr.id DESC
                """).param(factId).query(Review.class).list();
    }

    @Transactional
    public long create(Viewer actor, long brandId, FactInput input) {
        requireEditor(actor);
        lockWritableBrand(actor, brandId);
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO brand_knowledge(enterprise_id,brand_id,created_by) VALUES (?,?,?)")
                .params(actor.enterpriseId(),brandId,actor.userId()).update(key,"id");
        long factId = key.getKey().longValue();
        insertRevision(actor, factId, 1, input);
        audit(actor, brandId, "CREATE", factId);
        return factId;
    }

    @Transactional
    public long revise(Viewer actor, long brandId, long factId, FactInput input) {
        requireEditor(actor);
        lockWritableBrand(actor, brandId);
        fact(actor, brandId, factId, true);
        Revision latest = db.sql("""
                SELECT id,revision_no,fact_content,evidence_url,effective_at,expires_at,status,created_by,created_at
                FROM knowledge_revision WHERE knowledge_id=? ORDER BY revision_no DESC LIMIT 1
                """).param(factId).query(Revision.class).single();
        if ("DRAFT".equals(latest.status()) || "PENDING".equals(latest.status())) {
            throw conflict("当前事实已有草稿或待审核版本");
        }
        long id = insertRevision(actor, factId, latest.revisionNo()+1, input);
        audit(actor, brandId, "REVISE", factId);
        return id;
    }

    @Transactional
    public void submit(Viewer actor, long brandId, long factId, long revisionId, FactInput input) {
        requireEditor(actor);
        lockWritableBrand(actor, brandId);
        fact(actor, brandId, factId, true);
        if (input != null) {
            fields(db.sql("""
                    UPDATE knowledge_revision SET fact_content=:text,evidence_url=:url,effective_at=:effective,expires_at=:expires
                    WHERE id=:id AND knowledge_id=:fact AND status='DRAFT'
                    """), input).param("id",revisionId).param("fact",factId).update();
        }
        if (db.sql("""
                UPDATE knowledge_revision SET status='PENDING' WHERE id=? AND knowledge_id=? AND status='DRAFT'
                """).params(revisionId,factId).update()!=1) {
            throw conflict("只有草稿版本可以送审");
        }
        audit(actor, brandId, "SUBMIT", factId);
    }

    @Transactional
    public void review(Viewer actor, long brandId, long factId, long revisionId, ReviewInput input) {
        if (!List.of("ENTERPRISE_ADMIN","REVIEWER").contains(actor.role())) {
            throw AuthService.forbidden();
        }
        if (!"APPROVED".equals(input.decision()) && !"REJECTED".equals(input.decision())) {
            throw badRequest("审核结论无效");
        }
        String reason = input.reason() == null ? null : input.reason().strip();
        if (reason != null && reason.length()>1000 || "REJECTED".equals(input.decision()) && (reason==null || reason.isBlank())) {
            throw badRequest("驳回时填写原因，最多 1000 个字符");
        }
        lockWritableBrand(actor,brandId);
        fact(actor,brandId,factId,true);
        if (db.sql("UPDATE knowledge_revision SET status=? WHERE id=? AND knowledge_id=? AND status='PENDING'")
                .params(input.decision(),revisionId,factId).update()!=1) {
            throw conflict("仅待审核版本可以审批");
        }
        db.sql("""
                INSERT INTO knowledge_review(revision_id,reviewer_id,decision,reason)
                VALUES (:revision,:reviewer,:decision,:reason)
                """).param("revision",revisionId).param("reviewer",actor.userId())
                .param("decision",input.decision()).param("reason",reason).update();
        if ("APPROVED".equals(input.decision())) {
            db.sql("""
                    UPDATE brand_knowledge SET active_revision_id=? WHERE id=? AND enterprise_id=? AND brand_id=?
                    """).params(revisionId,factId,actor.enterpriseId(),brandId).update();
        }
        audit(actor,brandId,input.decision(),factId);
    }

    void requireBrand(Viewer actor, long id) {
        if (actor.enterpriseId()==null) {
            throw AuthService.forbidden();
        }
        db.sql("SELECT id FROM brand WHERE id=? AND enterprise_id=?")
                .params(id,actor.enterpriseId()).query(Long.class).optional().orElseThrow(KnowledgeService::notFound);
    }

    void lockWritableBrand(Viewer actor, long id) {
        requireBrand(actor,id);
        db.sql("SELECT id FROM brand WHERE id=? AND enterprise_id=? AND status='ACTIVE' FOR UPDATE")
                .params(id,actor.enterpriseId()).query(Long.class).optional().orElseThrow(KnowledgeService::notFound);
        db.sql("""
                SELECT m.user_id FROM enterprise_member m JOIN enterprise e ON e.id=m.enterprise_id
                JOIN sys_user u ON u.id=m.user_id
                WHERE m.enterprise_id=? AND m.user_id=? AND m.status='ACTIVE'
                AND m.role=? AND e.status='ACTIVE' AND u.status='ACTIVE'
                """).params(actor.enterpriseId(),actor.userId(),actor.role())
                .query(Long.class).optional().orElseThrow(AuthService::forbidden);
    }

    void requireEditor(Viewer actor) {
        if (!List.of("ENTERPRISE_ADMIN","OPERATOR").contains(actor.role())) {
            throw AuthService.forbidden();
        }
    }

    private void fact(Viewer actor, long brandId, long factId, boolean lock) {
        String statement = "SELECT id FROM brand_knowledge WHERE id=? AND enterprise_id=? AND brand_id=?";
        db.sql(lock ? statement + " FOR UPDATE" : statement).params(factId,actor.enterpriseId(),brandId)
                .query(Long.class).optional().orElseThrow(KnowledgeService::notFound);
    }

    private long insertRevision(Viewer actor, long factId, int number, FactInput input) {
        var key = new GeneratedKeyHolder();
        fields(db.sql("""
                INSERT INTO knowledge_revision(knowledge_id,revision_no,fact_content,evidence_url,effective_at,expires_at,created_by)
                VALUES(:fact,:number,:text,:url,:effective,:expires,:actor)
                """), input).param("fact",factId).param("number",number).param("actor",actor.userId()).update(key,"id");
        return key.getKey().longValue();
    }

    private JdbcClient.StatementSpec fields(JdbcClient.StatementSpec statement, FactInput input) {
        String text = AuthService.required(input.factContent(), 12000, "请输入事实，最多 12000 个字符");
        String url = input.evidenceUrl()==null || input.evidenceUrl().isBlank() ? null : input.evidenceUrl().strip();
        if (url!=null && (url.length()>2048 || !(url.startsWith("https://") || url.startsWith("http://")))) {
            throw badRequest("证据链接须为 HTTP 或 HTTPS 地址");
        }
        if (input.effectiveAt()!=null && input.expiresAt()!=null && !input.expiresAt().isAfter(input.effectiveAt())) {
            throw badRequest("失效时间须晚于生效时间");
        }
        return statement.param("text",text).param("url",url).param("effective",input.effectiveAt()).param("expires",input.expiresAt());
    }

    private void audit(Viewer actor, long brandId, String action, long id) {
        db.sql("""
                INSERT INTO operation_audit(enterprise_id,brand_id,actor_user_id,action,object_type,object_id,outcome,trace_id)
                VALUES (?,?,?,?,'KNOWLEDGE',?,'SUCCESS',?)
                """).params(actor.enterpriseId(),brandId,actor.userId(),action,id,UUID.randomUUID().toString()).update();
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

    public record FactInput(String factContent,String evidenceUrl,LocalDateTime effectiveAt,LocalDateTime expiresAt) {}
    public record ReviewInput(String decision,String reason) {}
    public record Review(long revisionId,long reviewerId,String decision,String reason,LocalDateTime reviewedAt) {}
    public record Revision(long id,int revisionNo,String factContent,String evidenceUrl,LocalDateTime effectiveAt,
                           LocalDateTime expiresAt,String status,long createdBy,LocalDateTime createdAt) {}
    public record Fact(long id,Long activeRevisionId,long revisionId,int revisionNo,String factContent,String evidenceUrl,
                       LocalDateTime effectiveAt,LocalDateTime expiresAt,String status) {}
}
