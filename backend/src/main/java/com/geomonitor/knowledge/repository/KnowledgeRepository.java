package com.geomonitor.knowledge.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.repository.PageQueries;
import com.geomonitor.common.repository.projection.PageRows;
import com.geomonitor.knowledge.entity.KnowledgeRevision;
import com.geomonitor.knowledge.repository.projection.KnowledgeFactRow;
import com.geomonitor.knowledge.repository.projection.KnowledgeReviewRow;

@Repository
@Profile("mysql")
public class KnowledgeRepository {
    private final JdbcClient db;

    public KnowledgeRepository(JdbcClient db) {
        this.db = db;
    }

    /** 事实管理列表展示最新版本，便于继续编辑草稿或处理待审核版本。 */
    public List<KnowledgeFactRow> list(long enterpriseId, long brandId) {
        return db.sql("""
                SELECT k.id, k.active_revision_id, r.id AS revision_id, r.revision_no, r.fact_content,
                       r.evidence_url, r.effective_at, r.expires_at, r.status
                FROM brand_knowledge k
                JOIN knowledge_revision r ON r.knowledge_id=k.id
                WHERE k.enterprise_id=? AND k.brand_id=?
                AND r.revision_no=(SELECT MAX(x.revision_no) FROM knowledge_revision x WHERE x.knowledge_id=k.id)
                ORDER BY k.id DESC
                """).params(enterpriseId, brandId).query(KnowledgeFactRow.class).list();
    }

    private static final String FACT_COLUMNS = """
            k.id, k.active_revision_id, r.id AS revision_id, r.revision_no, r.fact_content,
            r.evidence_url, r.effective_at, r.expires_at, r.status
            """;
    private static final String FACT_SCOPE = """
            FROM brand_knowledge k JOIN knowledge_revision r ON r.knowledge_id=k.id
            WHERE k.enterprise_id=:enterprise AND k.brand_id=:brand
            """;
    private static final String LATEST_REVISION = """
            AND r.revision_no=(SELECT MAX(x.revision_no) FROM knowledge_revision x WHERE x.knowledge_id=k.id)
            """;
    private static final String ACTIVE_REVISION = """
            AND r.status='APPROVED' AND (r.effective_at IS NULL OR r.effective_at<=:now)
            AND r.revision_no=(SELECT MAX(x.revision_no) FROM knowledge_revision x
                WHERE x.knowledge_id=k.id AND x.status='APPROVED'
                AND (x.effective_at IS NULL OR x.effective_at<=:now))
            AND (r.expires_at IS NULL OR r.expires_at>:now)
            """;

    public PageRows<KnowledgeFactRow> page(long enterprise, long brand, boolean overview, PageRequest page) {
        var scope = Map.of("enterprise", enterprise, "brand", brand);
        if (overview) {
            return PageQueries.select(db, FACT_COLUMNS, FACT_SCOPE + ACTIVE_REVISION, "ORDER BY k.id DESC",
                    Map.of("enterprise", enterprise, "brand", brand,
                            "now", LocalDateTime.now(BusinessTime.OFFSET)), page, KnowledgeFactRow.class);
        }
        return PageQueries.select(db, FACT_COLUMNS, FACT_SCOPE + LATEST_REVISION, "ORDER BY k.id DESC",
                scope, page, KnowledgeFactRow.class);
    }

    /** 取已到生效时间的最新审核通过版本，再排除过期记录；过期后不回退旧版本。 */
    public List<KnowledgeFactRow> overview(long enterpriseId, long brandId) {
        return db.sql("""
                SELECT k.id, k.active_revision_id, r.id AS revision_id, r.revision_no, r.fact_content,
                       r.evidence_url, r.effective_at, r.expires_at, r.status
                FROM brand_knowledge k JOIN knowledge_revision r ON r.knowledge_id=k.id
                WHERE k.enterprise_id=? AND k.brand_id=? AND r.status='APPROVED'
                AND (r.effective_at IS NULL OR r.effective_at<=CURRENT_TIMESTAMP(6))
                AND r.revision_no=(SELECT MAX(x.revision_no) FROM knowledge_revision x
                    WHERE x.knowledge_id=k.id AND x.status='APPROVED'
                    AND (x.effective_at IS NULL OR x.effective_at<=CURRENT_TIMESTAMP(6)))
                AND (r.expires_at IS NULL OR r.expires_at>CURRENT_TIMESTAMP(6))
                ORDER BY k.id DESC
                """).params(enterpriseId, brandId).query(KnowledgeFactRow.class).list();
    }

    public List<KnowledgeRevision> revisions(long factId) {
        return db.sql("""
                SELECT id,revision_no,fact_content,evidence_url,effective_at,expires_at,status,created_by,created_at
                FROM knowledge_revision WHERE knowledge_id=? ORDER BY revision_no DESC
                """).param(factId).query(KnowledgeRevision.class).list();
    }

    public List<KnowledgeReviewRow> reviews(long factId) {
        return db.sql("""
                SELECT kr.revision_id,kr.reviewer_id,kr.decision,kr.reason,kr.reviewed_at
                FROM knowledge_review kr JOIN knowledge_revision r ON r.id=kr.revision_id
                WHERE r.knowledge_id=? ORDER BY kr.id DESC
                """).param(factId).query(KnowledgeReviewRow.class).list();
    }

    public long insertFact(long enterpriseId, long brandId, long userId) {
        var key = new GeneratedKeyHolder();
        db.sql("INSERT INTO brand_knowledge(enterprise_id,brand_id,created_by) VALUES (?,?,?)")
                .params(enterpriseId,brandId,userId).update(key,"id");
        return key.getKey().longValue();
    }

    public KnowledgeRevision latestRevision(long factId) {
        return db.sql("""
                SELECT id,revision_no,fact_content,evidence_url,effective_at,expires_at,status,created_by,created_at
                FROM knowledge_revision WHERE knowledge_id=? ORDER BY revision_no DESC LIMIT 1
                """).param(factId).query(KnowledgeRevision.class).single();
    }

    public void updateDraft(long factId, long revisionId, String text, String url, LocalDateTime effectiveAt, LocalDateTime expiresAt) {
        db.sql("""
                    UPDATE knowledge_revision SET fact_content=:text,evidence_url=:url,effective_at=:effective,expires_at=:expires
                    WHERE id=:id AND knowledge_id=:fact AND status='DRAFT'
                    """)
                .param("text", text).param("url", url).param("effective", effectiveAt).param("expires", expiresAt).param("id",revisionId).param("fact",factId).update();
    }

    public int submit(long factId, long revisionId) {
        return db.sql("""
                UPDATE knowledge_revision SET status='PENDING' WHERE id=? AND knowledge_id=? AND status='DRAFT'
                """).params(revisionId,factId).update();
    }

    public int decide(long factId, long revisionId, String decision) {
        return db.sql("UPDATE knowledge_revision SET status=? WHERE id=? AND knowledge_id=? AND status='PENDING'")
                .params(decision,revisionId,factId).update();
    }

    public void insertReview(long revisionId, long userId, String decision, String reason) {
        db.sql("""
                INSERT INTO knowledge_review(revision_id,reviewer_id,decision,reason)
                VALUES (:revision,:reviewer,:decision,:reason)
                """).param("revision",revisionId).param("reviewer",userId)
                .param("decision",decision).param("reason",reason).update();
    }

    public void activateRevision(long enterpriseId, long brandId, long factId, long revisionId) {
        db.sql("""
                    UPDATE brand_knowledge SET active_revision_id=? WHERE id=? AND enterprise_id=? AND brand_id=?
                    """).params(revisionId,factId,enterpriseId,brandId).update();
    }

    public Optional<Long> fact(long enterpriseId, long brandId, long factId, boolean lock) {
        String statement = "SELECT id FROM brand_knowledge WHERE id=? AND enterprise_id=? AND brand_id=?";
        return db.sql(lock ? statement + " FOR UPDATE" : statement).params(factId,enterpriseId,brandId)
                .query(Long.class).optional();
    }

    public long insertRevision(long factId, int number, long userId, String text, String url, LocalDateTime effectiveAt, LocalDateTime expiresAt) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO knowledge_revision(knowledge_id,revision_no,fact_content,evidence_url,effective_at,expires_at,created_by)
                VALUES(:fact,:number,:text,:url,:effective,:expires,:actor)
                """)
                .param("text", text).param("url", url).param("effective", effectiveAt).param("expires", expiresAt).param("fact",factId).param("number",number).param("actor",userId).update(key,"id");
        return key.getKey().longValue();
    }

    public void audit(long enterpriseId, long brandId, long userId, String action, long id, String traceId) {
        db.sql("""
                INSERT INTO operation_audit(enterprise_id,brand_id,actor_user_id,action,object_type,object_id,outcome,trace_id)
                VALUES (?,?,?,?,'KNOWLEDGE',?,'SUCCESS',?)
                """).params(enterpriseId,brandId,userId,action,id,traceId).update();
    }
}
