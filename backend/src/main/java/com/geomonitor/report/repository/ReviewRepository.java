package com.geomonitor.report.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.geomonitor.report.dto.ReviewRequest;
import com.geomonitor.report.repository.projection.FactVerdictRow;
import com.geomonitor.report.repository.projection.ReviewTaskRow;

/** 按报告所属批次查询，避免事实和引用联表相乘。写入前由服务锁定品牌并核对回答范围。 */
@Repository
@Profile("mysql")
public class ReviewRepository {
    private final JdbcClient db;

    public ReviewRepository(JdbcClient db) {
        this.db = db;
    }

    public List<ReviewTaskRow> tasks(long enterprise, long brand, long batch, String version) {
        return tasks(enterprise,brand,batch,version,null);
    }

    public List<ReviewTaskRow> tasks(long enterprise, long brand, long batch, String version, Long result) {
        return db.sql("""
                SELECT p.id AS platform_id,p.name AS platform,t.question_id,
                       t.query_params->>'$.category' AS category,r.id AS result_id,
                       r.question_snapshot AS question,r.answer_full_text AS answer,
                       COALESCE(r.fact_versions_snapshot,t.query_params->'$.facts',JSON_ARRAY()) AS fact_snapshot,
                       a.mentioned,a.recommended,a.assessed_by AS reviewer,a.assessed_at AS reviewed_at,a.id AS assessment_id
                FROM monitor_task t JOIN platform_channel c ON t.channel_id=c.id JOIN platform p ON p.id=c.platform_id
                LEFT JOIN monitor_result r ON r.task_id=t.id AND r.enterprise_id=t.enterprise_id AND r.brand_id=t.brand_id
                LEFT JOIN result_assessment a ON a.result_id=r.id AND a.rule_version=?
                WHERE t.enterprise_id=? AND t.brand_id=? AND t.batch_id=? AND c.source_layer='API'
                  AND (? IS NULL OR r.id=?)
                ORDER BY c.display_order,p.id,t.id
                """).param(version).param(enterprise).param(brand).param(batch).param(result).param(result).query(ReviewTaskRow.class).list();
    }

    public List<FactVerdictRow> verdicts(long enterprise, long brand, long batch, String version) {
        return db.sql("""
                SELECT f.assessment_id,f.revision_id,f.verdict FROM fact_check f
                JOIN result_assessment a ON a.id=f.assessment_id JOIN monitor_result r ON r.id=a.result_id
                JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id AND t.brand_id=r.brand_id
                WHERE t.enterprise_id=? AND t.brand_id=? AND t.batch_id=? AND a.rule_version=?
                """).params(enterprise,brand,batch,version).query(FactVerdictRow.class).list();
    }

    public boolean ownsRevision(long enterprise, long brand, long revision) {
        return db.sql("""
                SELECT 1 FROM knowledge_revision r JOIN brand_knowledge k ON k.id=r.knowledge_id
                WHERE r.id=? AND k.enterprise_id=? AND k.brand_id=?
                """).params(revision,enterprise,brand).query(Integer.class).optional().isPresent();
    }

    public void save(long enterprise, long brand, long user, long result, String version, ReviewRequest input) {
        db.sql("""
                INSERT INTO result_assessment(result_id,rule_version,mentioned,recommended,assessed_by,assessed_at)
                VALUES (?,?,?,?,?,NOW(6)) ON DUPLICATE KEY UPDATE
                mentioned=?,recommended=?,assessed_by=?,assessed_at=NOW(6)
                """).params(result,version,input.mentioned(),input.recommended(),user,
                        input.mentioned(),input.recommended(),user).update();
        long assessment = db.sql("SELECT id FROM result_assessment WHERE result_id=? AND rule_version=?")
                .params(result,version).query(Long.class).single();
        input.facts().forEach((revision, verdict) -> db.sql("""
                INSERT INTO fact_check(assessment_id,revision_id,verdict,checked_by,checked_at)
                VALUES (?,?,?,?,NOW(6)) ON DUPLICATE KEY UPDATE verdict=?,checked_by=?,checked_at=NOW(6)
                """).params(assessment,revision,verdict,user,verdict,user).update());
        input.citations().forEach((sequence, status) -> db.sql("""
                UPDATE monitor_citation SET verification_status=?,verified_by=IF(?='PENDING',NULL,?),
                    verified_at=IF(?='PENDING',NULL,NOW(6)) WHERE result_id=? AND sequence_no=?
                """).params(status,status,user,status,result,sequence).update());
        db.sql("""
                INSERT INTO operation_audit(enterprise_id,brand_id,actor_user_id,action,object_type,object_id,outcome,trace_id)
                VALUES (?,?,?,'REVIEW','MONITOR_RESULT',?,'SUCCESS',?)
                """).params(enterprise,brand,user,result,UUID.randomUUID().toString()).update();
    }
}
