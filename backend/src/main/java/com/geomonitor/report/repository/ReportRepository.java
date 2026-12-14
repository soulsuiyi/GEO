package com.geomonitor.report.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.repository.PageQueries;
import com.geomonitor.common.repository.projection.PageRows;
import com.geomonitor.report.entity.MonitoringGap;
import com.geomonitor.report.repository.projection.ChannelComparisonRow;
import com.geomonitor.report.repository.projection.DiagnosisReportRow;
import com.geomonitor.report.repository.projection.MonitoringFailureRow;
import com.geomonitor.report.repository.projection.MonitoringResultRow;
import com.geomonitor.report.repository.projection.MonitoringTrendRow;
import com.geomonitor.report.repository.projection.ReportCitationRow;

/** 按企业和品牌读取历史报告、回答证据及同题对照，并记录缺口。 */
@Repository
@Profile("mysql")
public class ReportRepository {
    private final JdbcClient db;

    public ReportRepository(JdbcClient db) {
        this.db = db;
    }

    public List<DiagnosisReportRow> reports(long enterpriseId, long brandId) {
        return db.sql("""
                SELECT r.id,r.batch_id,b.plan_id,r.status,r.rule_version,r.created_at,r.metrics_snapshot,
                    CAST(b.platform_snapshot->>'$.webBatchId' AS UNSIGNED) AS web_batch_id
                FROM baseline_report r JOIN monitor_batch b ON b.id=r.batch_id
                  AND b.enterprise_id=r.enterprise_id AND b.brand_id=r.brand_id
                WHERE r.enterprise_id=? AND r.brand_id=? ORDER BY r.id DESC LIMIT 100
                """).params(enterpriseId, brandId).query(DiagnosisReportRow.class).list();
    }

    public PageRows<DiagnosisReportRow> reportPage(long enterprise, long brand, boolean monitoring, PageRequest page) {
        String planFilter = monitoring ? " AND b.plan_id IS NOT NULL" : " AND b.plan_id IS NULL";
        return PageQueries.select(db, """
                r.id,r.batch_id,b.plan_id,r.status,r.rule_version,r.created_at,r.metrics_snapshot,
                CAST(b.platform_snapshot->>'$.webBatchId' AS UNSIGNED) AS web_batch_id
                """, """
                FROM baseline_report r JOIN monitor_batch b ON b.id=r.batch_id
                    AND b.enterprise_id=r.enterprise_id AND b.brand_id=r.brand_id
                WHERE r.enterprise_id=:enterprise AND r.brand_id=:brand
                """ + planFilter, "ORDER BY r.id DESC", Map.of("enterprise", enterprise, "brand", brand),
                page, DiagnosisReportRow.class);
    }

    public List<MonitoringResultRow> results(long enterpriseId, long brandId, long batchId) {
        return db.sql("""
                SELECT r.id,p.name AS platform,r.source_layer,r.question_snapshot,r.answer_full_text,r.captured_at,
                       ci.source_url,ci.cited_snippet,r.capture_method,r.model_version
                FROM monitor_result r JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id
                     AND t.brand_id=r.brand_id
                JOIN platform_channel c ON c.id=t.channel_id JOIN platform p ON p.id=c.platform_id
                LEFT JOIN monitor_citation ci ON ci.result_id=r.id AND ci.sequence_no=1
                WHERE r.enterprise_id=? AND r.brand_id=? AND t.batch_id=? ORDER BY r.id
                """).params(enterpriseId, brandId, batchId).query(MonitoringResultRow.class).list();
    }

    public List<ReportCitationRow> reportCitations(long enterprise, long brand, long batch) {
        return db.sql("""
                SELECT c.result_id,c.sequence_no,c.source_url AS url,c.cited_snippet AS snippet,
                       c.origin,c.verification_status
                FROM monitor_citation c JOIN monitor_result r ON r.id=c.result_id
                JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id AND t.brand_id=r.brand_id
                WHERE r.enterprise_id=? AND r.brand_id=? AND t.batch_id=?
                ORDER BY c.result_id,c.sequence_no
                """).params(enterprise, brand, batch).query(ReportCitationRow.class).list();
    }

    /** 按报告生成日统计真实 API 任务；失败也进入分母，未判定不记为命中。 */
    public List<MonitoringTrendRow> apiTrends(long enterprise, long brand, String capture, String review) {
        return db.sql("""
                SELECT DATE(b.created_at) AS day,p.name AS platform,'API' AS source_layer,
                    COUNT(DISTINCT t.question_id) AS samples,
                    COUNT(DISTINCT CASE WHEN a.mentioned THEN t.question_id END) AS mentioned,
                    COUNT(DISTINCT CASE WHEN a.recommended THEN t.question_id END) AS recommended,
                    FALSE AS simulated,COUNT(DISTINCT CASE WHEN a.id IS NULL THEN r.id END) AS pending
                FROM baseline_report b JOIN monitor_task t ON t.batch_id=b.batch_id
                    AND t.enterprise_id=b.enterprise_id AND t.brand_id=b.brand_id
                JOIN platform_channel c ON c.id=t.channel_id JOIN platform p ON p.id=c.platform_id
                LEFT JOIN monitor_result r ON r.task_id=t.id AND r.enterprise_id=t.enterprise_id AND r.brand_id=t.brand_id
                LEFT JOIN result_assessment a ON a.result_id=r.id AND a.rule_version=?
                WHERE b.enterprise_id=? AND b.brand_id=? AND b.rule_version=? AND c.source_layer='API'
                  AND b.created_at>=CURRENT_DATE()-INTERVAL 29 DAY AND b.created_at<CURRENT_DATE()+INTERVAL 1 DAY
                GROUP BY DATE(b.created_at),p.id,p.name ORDER BY day DESC,p.name
                """).params(review,enterprise,brand,capture).query(MonitoringTrendRow.class).list();
    }

    public List<MonitoringTrendRow> trends(long enterpriseId, long brandId, String ruleVersion) {
        return db.sql("""
                SELECT DATE(r.captured_at) AS day,p.name AS platform,r.source_layer,
                    COUNT(DISTINCT t.question_id) AS samples,
                    COUNT(DISTINCT CASE WHEN a.mentioned THEN t.question_id END) AS mentioned,
                    COUNT(DISTINCT CASE WHEN a.recommended THEN t.question_id END) AS recommended,
                    TRUE AS simulated,0 AS pending
                FROM monitor_result r JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id
                     AND t.brand_id=r.brand_id
                JOIN platform_channel c ON c.id=t.channel_id JOIN platform p ON p.id=c.platform_id
                JOIN result_assessment a ON a.result_id=r.id AND a.rule_version=?
                WHERE r.enterprise_id=? AND r.brand_id=? AND r.captured_at>=CURRENT_DATE()-INTERVAL 29 DAY
                GROUP BY DATE(r.captured_at),p.name,r.source_layer ORDER BY day DESC,p.name,r.source_layer
                """).params(ruleVersion, enterpriseId, brandId).query(MonitoringTrendRow.class).list();
    }

    public List<MonitoringGap> gaps(long enterpriseId, long brandId, long batchId) {
        return db.sql("""
                SELECT g.id,g.result_id,g.gap_type,g.description,g.evidence_excerpt
                FROM gap_finding g JOIN monitor_result r ON r.id=g.result_id
                JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id AND t.brand_id=r.brand_id
                WHERE r.enterprise_id=? AND r.brand_id=? AND t.batch_id=? ORDER BY g.id DESC
                """).params(enterpriseId, brandId, batchId).query(MonitoringGap.class).list();
    }

    public Optional<String> answer(long enterpriseId, long brandId, long batchId, long resultId) {
        return db.sql("""
                SELECT r.answer_full_text FROM monitor_result r JOIN monitor_task t ON t.id=r.task_id
                AND t.enterprise_id=r.enterprise_id AND t.brand_id=r.brand_id
                WHERE r.id=? AND r.enterprise_id=? AND r.brand_id=? AND t.batch_id=?
                """).params(resultId, enterpriseId, brandId, batchId).query(String.class)
                .optional();
    }

    public void insertGap(long resultId, String gapType, String description, String evidence, long userId) {
        db.sql("""
                INSERT INTO gap_finding(result_id,gap_type,description,evidence_excerpt,created_by) VALUES (?,?,?,?,?)
                """).params(resultId, gapType, description, evidence, userId).update();
    }

    public Optional<DiagnosisReportRow> report(long enterprise, long brand, long id) {
        return db.sql("""
                SELECT r.id,r.batch_id,b.plan_id,r.status,r.rule_version,r.created_at,r.metrics_snapshot,
                    CAST(b.platform_snapshot->>'$.webBatchId' AS UNSIGNED) AS web_batch_id
                FROM baseline_report r JOIN monitor_batch b ON b.id=r.batch_id
                AND b.enterprise_id=r.enterprise_id AND b.brand_id=r.brand_id
                WHERE r.enterprise_id=? AND r.brand_id=? AND r.id=?
                """).params(enterprise, brand, id).query(DiagnosisReportRow.class).optional();
    }

    public List<MonitoringFailureRow> failures(long enterprise, long brand, long batch) {
        return db.sql("""
                SELECT t.id AS task_id, p.name AS platform, c.source_layer, t.outcome_code AS failure_code,
                       NULLIF(t.query_params->>'$.question','null') AS question,
                       a.attempt_no, a.error_code AS attempt_failure_code, a.duration_ms
                FROM monitor_task t JOIN platform_channel c ON c.id=t.channel_id
                JOIN platform p ON p.id=c.platform_id
                LEFT JOIN monitor_attempt a ON a.task_id=t.id
                WHERE t.enterprise_id=? AND t.brand_id=? AND t.batch_id=? AND t.status IN ('FAILED','CANCELLED')
                ORDER BY t.id, a.attempt_no
                """).params(enterprise, brand, batch).query(MonitoringFailureRow.class).list();
    }

    /** 保留任务最终状态。每次实际 API 调用单独写入执行尝试。 */
    public List<ChannelComparisonRow> comparisonRows(long enterprise, long brand, long batch, String channel) {
        return db.sql("""
                SELECT t.question_id,COALESCE(r.question_snapshot,t.query_params->>'$.question') AS question,
                    p.id AS platform_id,p.name AS platform,c.code AS channel,
                    DATE(COALESCE(r.captured_at,t.scheduled_at)) AS day,t.status,t.outcome_code AS failure,
                    r.id AS result_id,t.query_params->>'$.category' AS category,a.mentioned,a.recommended,
                    (SELECT COUNT(*) FROM fact_check f WHERE f.assessment_id=a.id AND f.verdict IN ('CORRECT','INCORRECT')) AS facts,
                    (SELECT COUNT(*) FROM fact_check f WHERE f.assessment_id=a.id AND f.verdict='CORRECT') AS correct,
                    (SELECT COUNT(*) FROM monitor_citation m WHERE m.result_id=r.id AND m.verification_status IN ('VALID','INVALID')) AS citations,
                    (SELECT COUNT(*) FROM monitor_citation m WHERE m.result_id=r.id AND m.verification_status='VALID') AS valid
                FROM monitor_task t JOIN monitor_batch b ON b.id=t.batch_id
                    AND b.enterprise_id=t.enterprise_id AND b.brand_id=t.brand_id
                JOIN platform_channel c ON c.id=t.channel_id
                JOIN platform p ON p.id=c.platform_id
                LEFT JOIN monitor_result r ON r.task_id=t.id AND r.enterprise_id=t.enterprise_id AND r.brand_id=t.brand_id
                LEFT JOIN result_assessment a ON a.id=(SELECT MAX(latest.id) FROM result_assessment latest WHERE latest.result_id=r.id)
                WHERE t.enterprise_id=? AND t.brand_id=? AND t.batch_id=? AND c.code=?
                    AND (c.code='API' OR b.platform_snapshot->>'$.mode'='REAL_DEVICE')
                ORDER BY p.id,t.question_id,t.id
                """).params(enterprise, brand, batch, channel).query(ChannelComparisonRow.class).list();
    }

    /** 保存外部回答和本地题目快照，调用方仅在采集成功后写入。 */
}
