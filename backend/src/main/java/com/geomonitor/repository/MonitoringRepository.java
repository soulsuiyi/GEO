package com.geomonitor.repository;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.common.enums.CitationOrigin;
import com.geomonitor.entity.MonitoringGap;
import com.geomonitor.entity.MonitoringPlan;
import com.geomonitor.repository.projection.DiagnosisReportRow;
import com.geomonitor.repository.projection.ChannelComparisonRow;
import com.geomonitor.repository.projection.DueMonitoringPlanRow;
import com.geomonitor.repository.projection.MonitoringChannelRow;
import com.geomonitor.repository.projection.MonitoringFactRow;
import com.geomonitor.repository.projection.MonitoringFailureRow;
import com.geomonitor.repository.projection.MonitoringQuestionRow;
import com.geomonitor.repository.projection.MonitoringResultRow;
import com.geomonitor.repository.projection.ReportCitationRow;
import com.geomonitor.repository.projection.MonitoringTrendRow;
import com.geomonitor.repository.projection.StoredMonitoringPlanRow;
import com.geomonitor.repository.projection.PageRows;
import com.geomonitor.dto.PageRequest;

@Repository
@Profile("mysql")
public class MonitoringRepository {
    private final JdbcClient db;

    public MonitoringRepository(JdbcClient db) {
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

    public List<MonitoringTrendRow> trends(long enterpriseId, long brandId, String ruleVersion) {
        return db.sql("""
                SELECT DATE(r.captured_at) AS day,p.name AS platform,r.source_layer,
                    COUNT(DISTINCT t.question_id) AS samples,
                    COUNT(DISTINCT CASE WHEN a.mentioned THEN t.question_id END) AS mentioned,
                    COUNT(DISTINCT CASE WHEN a.recommended THEN t.question_id END) AS recommended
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

    public List<MonitoringPlan> plans(long enterpriseId, long brandId) {
        return db.sql("""
                SELECT id,name,source_report_id,interval_days,status,next_run_at,collection_mode
                FROM monitor_plan WHERE enterprise_id=? AND brand_id=? ORDER BY id DESC
                """).params(enterpriseId, brandId).query(MonitoringPlan.class).list();
    }

    public List<Long> batchQuestionIds(long enterpriseId, long brandId, long batchId) {
        return db.sql("""
                    SELECT DISTINCT question_id FROM monitor_task
                    WHERE enterprise_id=? AND brand_id=? AND batch_id=?
                    """).params(enterpriseId, brandId, batchId).query(Long.class).list();
    }

    public List<Long> batchChannelIds(long enterpriseId, long brandId, long batchId) {
        return db.sql("""
                    SELECT DISTINCT channel_id FROM monitor_task
                    WHERE enterprise_id=? AND brand_id=? AND batch_id=?
                    """).params(enterpriseId, brandId, batchId).query(Long.class).list();
    }

    public long insertPlan(long enterpriseId, long brandId, long userId, String name, Long sourceReportId,
                           String questionIds, String channelIds, int intervalDays, LocalDateTime nextRunAt, String mode) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_plan(enterprise_id,brand_id,name,source_report_id,question_ids,channel_ids,
                    interval_days,next_run_at,created_by,collection_mode)
                VALUES (:enterprise,:brand,:name,:report,:questions,:channels,:interval,:next,:actor,:mode)
                """).param("enterprise",enterpriseId).param("brand",brandId).param("name", name)
                .param("report", sourceReportId).param("questions", questionIds).param("channels", channelIds)
                .param("interval", intervalDays).param("next", nextRunAt)
                .param("actor", userId).param("mode", mode).update(key,"id");
        return key.getKey().longValue();
    }

    public void updatePlanStatus(long enterpriseId, long brandId, long id, String status) {
        db.sql("UPDATE monitor_plan SET status=? WHERE enterprise_id=? AND brand_id=? AND id=?")
                .params(status, enterpriseId, brandId, id).update();
    }

    public List<DueMonitoringPlanRow> duePlans(List<String> enabledModes) {
        return db.sql("""
                SELECT p.id,p.enterprise_id,p.brand_id,p.created_by,p.collection_mode,p.next_run_at FROM monitor_plan p
                JOIN brand b ON b.enterprise_id=p.enterprise_id AND b.id=p.brand_id AND b.status='ACTIVE'
                JOIN enterprise e ON e.id=b.enterprise_id AND e.status='ACTIVE'
                WHERE p.status='ACTIVE' AND p.next_run_at<=CURRENT_TIMESTAMP(6)
                  AND p.collection_mode IN (:modes)
                ORDER BY p.next_run_at LIMIT 12
                """).param("modes", enabledModes).query(DueMonitoringPlanRow.class).list();
    }

    /** 从数据库读取消息所指向的当前轮次和创建人。 */
    public Optional<DueMonitoringPlanRow> queuedPlan(long enterprise, long brand, long id, LocalDateTime dueAt) {
        return db.sql("""
                SELECT id,enterprise_id,brand_id,created_by,collection_mode,next_run_at
                FROM monitor_plan
                WHERE enterprise_id=? AND brand_id=? AND id=? AND next_run_at=? AND next_run_at<=CURRENT_TIMESTAMP(6)
                """).params(enterprise, brand, id, dueAt).query(DueMonitoringPlanRow.class).optional();
    }

    /** 在计划锁内检查最近三分钟是否有无报告批次，防止重复启动同一计划。 */
    public boolean hasUnfinishedPlanBatch(long enterprise, long brand, long planId) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM monitor_batch b
                WHERE b.enterprise_id=? AND b.brand_id=? AND b.plan_id=?
                  AND b.window_start > CURRENT_TIMESTAMP(6)-INTERVAL 3 MINUTE
                  AND NOT EXISTS(SELECT 1 FROM baseline_report r WHERE r.batch_id=b.id))
                """).params(enterprise, brand, planId).query(Boolean.class).single();
    }

    public boolean lockActiveBrand(long enterpriseId, long brandId) {
        return db.sql("""
                SELECT b.id FROM brand b JOIN enterprise e ON e.id=b.enterprise_id AND e.status='ACTIVE'
                WHERE b.id=? AND b.enterprise_id=? AND b.status='ACTIVE' FOR UPDATE
                """).params(brandId, enterpriseId).query(Long.class).optional().isPresent();
    }

    public void updateNextRun(long enterpriseId, long brandId, long id, LocalDateTime nextRunAt) {
        db.sql("UPDATE monitor_plan SET next_run_at=? WHERE id=? AND enterprise_id=? AND brand_id=?")
                .params(nextRunAt, id, enterpriseId, brandId).update();
    }

    /** 持久化发起时选定的平台及渠道，保留该批次的检测范围。 */
    public long insertBatch(long enterprise, long brand, Long planId, String trigger, LocalDateTime time, String platformSnapshot) {
        var batchKey = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_batch(enterprise_id,brand_id,trigger_type,batch_key,window_start,window_end,plan_id,platform_snapshot)
                VALUES (:enterprise,:brand,:trigger,:key,:start,:end,:plan,:platforms)
                """).param("enterprise",enterprise).param("brand",brand).param("trigger", trigger)
                .param("key", UUID.randomUUID().toString()).param("start", time).param("end", time.plusSeconds(1))
                .param("plan", planId).param("platforms", platformSnapshot).update(batchKey,"id");
        return batchKey.getKey().longValue();
    }

    public long insertReport(long enterprise, long brand, long actor, long batch, LocalDateTime time,
                             LocalDateTime windowEnd, String ruleVersion, String coverageSnapshot, String metricsSnapshot) {
        var report = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO baseline_report(enterprise_id,brand_id,window_start,window_end,rule_version,coverage_snapshot,
                    metrics_snapshot,status,created_by,batch_id)
                VALUES (?,?,?,?,?,?,?,'READY',?,?)
                """).params(enterprise, brand, time, windowEnd, ruleVersion,
                    coverageSnapshot, metricsSnapshot, actor, batch).update(report,"id");
        return report.getKey().longValue();
    }

    /** 诊断沿用知识库资料总览的版本选择口径，按企业、品牌和题目获取事实。 */
    public List<MonitoringFactRow> activeFacts(long enterprise, long brand, long questionId) {
        return db.sql("""
                SELECT r.id,r.fact_content FROM question_fact f JOIN brand_knowledge k
                  ON k.id=f.knowledge_id AND k.brand_id=f.brand_id AND k.enterprise_id=f.enterprise_id
                JOIN knowledge_revision r ON r.knowledge_id=k.id AND r.status='APPROVED'
                WHERE f.enterprise_id=? AND f.brand_id=? AND f.question_id=?
                AND (r.effective_at IS NULL OR r.effective_at<=CURRENT_TIMESTAMP(6))
                AND r.revision_no=(SELECT MAX(x.revision_no) FROM knowledge_revision x
                    WHERE x.knowledge_id=k.id AND x.status='APPROVED'
                    AND (x.effective_at IS NULL OR x.effective_at<=CURRENT_TIMESTAMP(6)))
                AND (r.expires_at IS NULL OR r.expires_at>CURRENT_TIMESTAMP(6)) ORDER BY r.id
                """).params(enterprise, brand, questionId).query(MonitoringFactRow.class).list();
    }

    public long insertSimulatedResult(long enterprise, long brand, long batch, LocalDateTime time, MonitoringChannelRow channel,
                                      MonitoringQuestionRow question, String factSnapshot, String samplingSnapshot,
                                      String answer, String ruleVersion) {
        var taskKey = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_task(enterprise_id,brand_id,batch_id,question_id,channel_id,round_no,scheduled_at,
                    status,started_at,completed_at,outcome_code,query_params)
                VALUES (?,?,?,?,?,1,?,'SUCCEEDED',?,?,'SIMULATED',JSON_OBJECT('simulated',true))
                """).params(enterprise,brand,batch,question.id(),channel.id(),time,time,time).update(taskKey,"id");
        long task = taskKey.getKey().longValue();
        db.sql("""
                INSERT INTO monitor_attempt(task_id,attempt_no,status,started_at,finished_at,duration_ms)
                VALUES (?,1,'SUCCEEDED',?,?,0)
                """).params(task, time, time).update();
        var resultKey = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_result(enterprise_id,brand_id,task_id,source_layer,capture_method,question_snapshot,
                    standard_answer_snapshot,fact_versions_snapshot,sampling_snapshot,answer_full_text,model_version,captured_at)
                VALUES (:enterprise,:brand,:task,:layer,'SIMULATED',:question,:standard,:facts,:config,:answer,:model,:time)
                """).param("enterprise",enterprise).param("brand",brand).param("task",task).param("layer", channel.layer())
                .param("question", question.questionText()).param("standard", question.standardAnswer()).param("facts", factSnapshot)
                .param("config", samplingSnapshot).param("answer", answer)
                .param("model", ruleVersion).param("time", time).update(resultKey,"id");
        return resultKey.getKey().longValue();
    }

    public long insertAssessment(long result, String ruleVersion, boolean mentioned, boolean recommended) {
        var assessmentKey = new GeneratedKeyHolder();
        db.sql("INSERT INTO result_assessment(result_id,rule_version,mentioned,recommended) VALUES (?,?,?,?)")
                .params(result, ruleVersion, mentioned, recommended).update(assessmentKey,"id");
        return assessmentKey.getKey().longValue();
    }

    public void insertSimulatedFactCheck(long assessmentId, long revisionId, boolean accurate) {
        db.sql("INSERT INTO fact_check(assessment_id,revision_id,verdict,evidence_excerpt) VALUES (?,?,?,?)")
                .params(assessmentId, revisionId, accurate?"CORRECT":"INCORRECT","模拟核验").update();
    }

    public void insertSimulatedCitation(long result, boolean valid) {
        db.sql("""
                INSERT INTO monitor_citation(result_id,sequence_no,source_url,cited_snippet,verification_status,origin)
                VALUES (?,1,'https://example.invalid/simulated','模拟引用片段',?,'SIMULATED')
                """).params(result,valid?"VALID":"INVALID").update();
    }

    public boolean sampledRecently(long enterprise, long brand, long plan, long question, long channel) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM monitor_task t JOIN monitor_batch b ON b.id=t.batch_id
                    AND b.enterprise_id=t.enterprise_id AND b.brand_id=t.brand_id
                WHERE t.enterprise_id=? AND t.brand_id=? AND b.plan_id=? AND t.question_id=? AND t.channel_id=?
                  AND t.status='SUCCEEDED' AND t.scheduled_at>CURRENT_TIMESTAMP(6)-INTERVAL 7 DAY)
                """).params(enterprise, brand, plan, question, channel).query(Boolean.class).single();
    }

    public List<MonitoringQuestionRow> questions(long enterprise, long brand) {
        return db.sql("""
                SELECT id,category,priority,question_text,standard_answer FROM question
                WHERE enterprise_id=? AND brand_id=? AND status='ACTIVE' AND confirmed_at IS NOT NULL
                ORDER BY priority='CORE' DESC,id LIMIT 101
                """).params(enterprise, brand).query(MonitoringQuestionRow.class).list();
    }

    public List<MonitoringQuestionRow> selectedQuestions(long enterprise, long brand, Iterable<Long> questionIds) {
        return db.sql("""
                SELECT id,category,priority,question_text,standard_answer FROM question
                WHERE enterprise_id=:enterprise AND brand_id=:brand AND status='ACTIVE' AND confirmed_at IS NOT NULL
                  AND id IN (:ids)
                ORDER BY priority='CORE' DESC,id
                """).param("enterprise", enterprise).param("brand", brand).param("ids", questionIds)
                .query(MonitoringQuestionRow.class).list();
    }

    /** 当前策略使用 API 和历史模拟渠道。真实端设备渠道由企业采集账号模块管理。 */
    public List<MonitoringChannelRow> channels() {
        return db.sql("""
                SELECT c.id,p.id AS platform_id,p.code AS platform_code,p.name,c.source_layer AS layer,c.adapter_code
                FROM platform_channel c
                JOIN platform p ON p.id=c.platform_id
                WHERE c.enabled=TRUE AND p.enabled=TRUE AND c.device_type IS NULL
                ORDER BY p.display_order,p.id,c.display_order,c.id
                """).query(MonitoringChannelRow.class).list();
    }

    public boolean isApiChannelCurrent(long id, String adapterCode) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM platform_channel c JOIN platform p ON p.id=c.platform_id
                    WHERE c.id=? AND c.adapter_code=? AND c.enabled=TRUE AND p.enabled=TRUE AND c.source_layer='API')
                """).params(id, adapterCode).query(Boolean.class).single();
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

    public Optional<StoredMonitoringPlanRow> plan(long enterprise, long brand, long id) {
        return db.sql("""
                SELECT question_ids,channel_ids,interval_days,status,next_run_at,collection_mode FROM monitor_plan
                WHERE enterprise_id=? AND brand_id=? AND id=? FOR UPDATE
                """).params(enterprise, brand, id).query(StoredMonitoringPlanRow.class).optional();
    }

    /** 直接从失败任务读取，覆盖全平台采集失败且没有结果行的情况。 */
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
    public long insertApiTask(long enterprise, long brand, long batch, long question, long channel,
                              LocalDateTime started, LocalDateTime finished, String failure, MonitoringQuestionRow questionSnapshot, String adapterCode) {
        String status = failure == null ? "SUCCEEDED" : "API_PLAN_PAUSED".equals(failure) ? "CANCELLED" : "FAILED";
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_task(enterprise_id,brand_id,batch_id,question_id,channel_id,round_no,scheduled_at,
                    status,started_at,completed_at,outcome_code,query_params,adapter_code)
                VALUES (?,?,?,?,?,1,?,?,?,?,?,JSON_OBJECT('simulated',false,'question',?,'category',?),?)
                """).param(enterprise).param(brand).param(batch).param(question).param(channel).param(started)
                .param(status).param(started).param(finished).param(failure == null ? "API_SUCCEEDED" : failure)
                .param(questionSnapshot.questionText()).param(questionSnapshot.category()).param(adapterCode).update(key, "id");
        return key.getKey().longValue();
    }

    public void insertApiAttempt(long task, int sequence, LocalDateTime started, LocalDateTime finished, String failure) {
        db.sql("""
                INSERT INTO monitor_attempt(task_id,attempt_no,status,error_code,started_at,finished_at,duration_ms)
                VALUES (?,?,?,?,?,?,?)
                """).param(task).param(sequence).param(failure == null ? "SUCCEEDED" : "FAILED").param(failure)
                .param(started).param(finished).param(Math.max(0, Duration.between(started, finished).toMillis())).update();
    }

    public boolean isPlanActive(long enterprise, long brand, long plan) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM monitor_plan WHERE enterprise_id=? AND brand_id=? AND id=? AND status='ACTIVE')
                """).params(enterprise, brand, plan).query(Boolean.class).single();
    }

    /** 核验计数只包含已明确判定的事实和引用。 */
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
    public long insertApiResult(long enterprise, long brand, long task, MonitoringQuestionRow question,
                                String facts, String sampling, String answer, String model, LocalDateTime captured) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_result(enterprise_id,brand_id,task_id,source_layer,capture_method,question_snapshot,
                    standard_answer_snapshot,fact_versions_snapshot,sampling_snapshot,answer_full_text,model_version,captured_at)
                VALUES (:enterprise,:brand,:task,'API','AUTOMATED',:question,:standard,:facts,:sampling,:answer,:model,:captured)
                """).param("enterprise", enterprise).param("brand", brand).param("task", task)
                .param("question", question.questionText()).param("standard", question.standardAnswer())
                .param("facts", facts).param("sampling", sampling).param("answer", answer)
                .param("model", model).param("captured", captured).update(key, "id");
        return key.getKey().longValue();
    }

    /** 保存实际返回的引用，初始状态为待核验。 */
    public void insertCitation(long result, int sequence, String url, String snippet, CitationOrigin origin) {
        db.sql("""
                INSERT INTO monitor_citation(result_id,sequence_no,source_url,cited_snippet,verification_status,origin)
                VALUES (:result,:sequence,:url,:snippet,'PENDING',:origin)
                """).param("result", result).param("sequence", sequence)
                .param("url", url).param("snippet", snippet).param("origin", origin.name()).update();
    }

    public void finishBatch(long enterprise, long brand, long batch, LocalDateTime end) {
        db.sql("UPDATE monitor_batch SET window_end=? WHERE enterprise_id=? AND brand_id=? AND id=?")
                .params(end, enterprise, brand, batch).update();
    }
}
