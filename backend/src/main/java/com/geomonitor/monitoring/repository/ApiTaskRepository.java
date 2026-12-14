package com.geomonitor.monitoring.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.geomonitor.common.constants.BusinessTime;
import com.geomonitor.monitoring.repository.projection.ApiBatchProgress;
import com.geomonitor.monitoring.repository.projection.ApiChannelCount;
import com.geomonitor.monitoring.repository.projection.ApiTaskRow;

/** API 派发与租约的持久化边界。非 API 批次的 api_status 为空，不参与扫描。 */
@Repository
@Profile("mysql")
public class ApiTaskRepository {
    private final JdbcClient db;

    public ApiTaskRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<Long> active(long enterprise, long brand, String fingerprint) {
        return db.sql("SELECT id FROM monitor_batch WHERE enterprise_id=? AND brand_id=? AND api_fingerprint=? FOR UPDATE")
                .params(enterprise, brand, fingerprint).query(Long.class).optional();
    }

    public void initialize(long batch, long actor, String fingerprint) {
        db.sql("UPDATE monitor_batch SET api_status='PENDING',api_actor=?,api_fingerprint=? WHERE id=?")
                .param(actor).param(fingerprint).param(batch).update();
    }

    public void add(long enterprise, long brand, long batch, long question, long channel, String adapter, String input) {
        db.sql("""
                INSERT INTO monitor_task(enterprise_id,brand_id,batch_id,question_id,channel_id,round_no,
                    scheduled_at,adapter_code,query_params)
                VALUES (?,?,?,?,?,1,NOW(6),?,?)
                """).params(enterprise, brand, batch, question, channel, adapter, input).update();
    }

    private static final String SCOPE = """
            FROM monitor_task t JOIN monitor_batch b ON b.id=t.batch_id
                AND b.enterprise_id=t.enterprise_id AND b.brand_id=t.brand_id
            JOIN platform_channel c ON c.id=t.channel_id
            """;
    private static final String READY = """
            b.api_status IN ('PENDING','RUNNING') AND (
                t.status='PENDING' OR (t.status='RETRY_WAIT' AND t.next_retry_at<=NOW(6))
                OR (t.status='RUNNING' AND t.lease_expires_at<=NOW(6)))
            """;

    /** 先按平台轮转，避免某一平台的大批量题目阻塞其他平台。 */
    public List<Long> due(int limit) {
        return db.sql("""
                SELECT t.id
                """ + SCOPE + """
                JOIN platform p ON p.id=c.platform_id
                JOIN brand br ON br.id=b.brand_id AND br.enterprise_id=b.enterprise_id AND br.status='ACTIVE'
                JOIN enterprise e ON e.id=b.enterprise_id AND e.status='ACTIVE'
                LEFT JOIN monitor_plan m ON m.id=b.plan_id AND m.enterprise_id=b.enterprise_id AND m.brand_id=b.brand_id
                WHERE (b.plan_id IS NULL OR m.status='ACTIVE') AND (p.api_next_at IS NULL OR p.api_next_at<=NOW(6))
                  AND (t.dispatched_at IS NULL OR t.dispatched_at < NOW(6)-INTERVAL 10 SECOND)
                  AND
                """ + READY + """
                ORDER BY ROW_NUMBER() OVER (PARTITION BY p.id ORDER BY t.scheduled_at,t.id), t.id LIMIT ?
                """).param(limit).query(Long.class).list();
    }

    public void dispatched(long id) {
        db.sql("UPDATE monitor_task SET dispatched_at=NOW(6) WHERE id=? AND status IN ('PENDING','RETRY_WAIT')")
                .param(id).update();
    }

    /** 消息仅提供候选 ID，任务归属始终来自数据库。 */
    public Optional<ApiTaskRow> candidate(long id) {
        return db.sql("""
                SELECT t.id,t.enterprise_id,t.brand_id,t.batch_id,c.platform_id,b.plan_id,b.api_actor AS actor,
                    b.window_start,b.platform_snapshot,t.query_params,
                    c.api_timeout_ms,c.api_retries,c.api_concurrency,c.api_interval_ms,
                    (SELECT COUNT(*) FROM monitor_attempt a WHERE a.task_id=t.id) AS attempts,
                    (t.status='RUNNING') AS expired
                """ + SCOPE + " WHERE t.id=? AND " + READY)
                .param(id).query(ApiTaskRow.class).optional();
    }

    public Optional<String> lock(long enterprise, long brand, long batch) {
        return db.sql("""
                SELECT api_status FROM monitor_batch WHERE enterprise_id=? AND brand_id=? AND id=?
                    AND api_status IS NOT NULL FOR UPDATE
                """).params(enterprise, brand, batch).query(String.class).optional();
    }

    /** 同一平台的限流决策在平台行锁内串行完成，事务结束后才发送请求。 */
    public boolean reserve(long platform, int concurrency, int intervalMs) {
        boolean allowed = db.sql("SELECT api_next_at IS NULL OR api_next_at<=NOW(6) FROM platform WHERE id=? FOR UPDATE")
                .param(platform).query(Boolean.class).single();
        if (!allowed) return false;
        int active = db.sql("""
                SELECT COUNT(*) FROM monitor_task t JOIN platform_channel c ON c.id=t.channel_id
                WHERE c.platform_id=? AND c.source_layer='API' AND t.status='RUNNING' AND t.lease_expires_at>NOW(6)
                """).param(platform).query(Integer.class).single();
        if (active >= concurrency) return false;
        db.sql("UPDATE platform SET api_next_at=TIMESTAMPADD(MICROSECOND,?,NOW(6)) WHERE id=?")
                .params(intervalMs * 1000L, platform).update();
        return true;
    }

    /** 平台返回 429 时，所有实例共同遵守供应商的冷却期。 */
    public void cooldown(long platform, long seconds) {
        db.sql("""
                UPDATE platform SET api_next_at=GREATEST(COALESCE(api_next_at,NOW(6)),TIMESTAMPADD(SECOND,?,NOW(6)))
                WHERE id=?
                """).params(seconds, platform).update();
    }

    public void defer(long id) {
        db.sql("UPDATE monitor_task SET dispatched_at=NULL WHERE id=? AND status IN ('PENDING','RETRY_WAIT')")
                .param(id).update();
    }

    public void start(ApiTaskRow task, String token) {
        db.sql("UPDATE monitor_batch SET api_status='RUNNING' WHERE id=?").param(task.batchId()).update();
        db.sql("""
                UPDATE monitor_task SET status='RUNNING',started_at=COALESCE(started_at,NOW(6)),dispatched_at=NULL,
                    lease_token=UUID_TO_BIN(?),lease_expires_at=NOW(6)+INTERVAL 60 SECOND,next_retry_at=NULL
                WHERE id=? AND batch_id=?
                """).params(token, task.id(), task.batchId()).update();
        db.sql("INSERT INTO monitor_attempt(task_id,attempt_no,status,started_at) VALUES (?,?,'RUNNING',NOW(6))")
                .params(task.id(), task.attempts()+1).update();
    }

    public boolean owns(long task, String token) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM monitor_task WHERE id=? AND status='RUNNING'
                    AND lease_token=UUID_TO_BIN(?) AND lease_expires_at>NOW(6))
                """).params(task, token).query(Boolean.class).single();
    }

    public void finish(long id, String failure, Long retryMs, Long duration) {
        db.sql("""
                UPDATE monitor_attempt SET status=?,error_code=?,finished_at=NOW(6),duration_ms=?
                WHERE task_id=? AND status='RUNNING'
                """).param(failure == null ? "SUCCEEDED" : "LEASE_EXPIRED".equals(failure) ? "EXPIRED" : "FAILED")
                .param(failure).param(duration).param(id).update();
        db.sql("""
                UPDATE monitor_task SET status=?,outcome_code=?,completed_at=IF(? IS NULL,NOW(6),NULL),
                    next_retry_at=TIMESTAMPADD(MICROSECOND,?,NOW(6)),dispatched_at=NULL,lease_token=NULL,lease_expires_at=NULL
                WHERE id=?
                """).param(retryMs != null ? "RETRY_WAIT" : failure == null ? "SUCCEEDED" : "FAILED")
                .param(failure == null ? "API_SUCCEEDED" : failure).param(retryMs)
                .param(retryMs == null ? null : retryMs*1000L).param(id).update();
    }

    public List<ApiChannelCount> counts(long batch) {
        return db.sql("""
                SELECT channel_id,COUNT(*) AS total,SUM(status='SUCCEEDED') AS succeeded FROM monitor_task
                WHERE batch_id=? GROUP BY channel_id
                """).param(batch).query(ApiChannelCount.class).list();
    }

    public boolean unfinished(long batch) {
        return db.sql("SELECT EXISTS(SELECT 1 FROM monitor_task WHERE batch_id=? AND status NOT IN ('SUCCEEDED','FAILED'))")
                .param(batch).query(Boolean.class).single();
    }

    public void terminal(long batch, String status, LocalDateTime end) {
        db.sql("UPDATE monitor_batch SET api_status=?,api_fingerprint=NULL,window_end=? WHERE id=?")
                .params(status, end, batch).update();
    }

    public void pause(long batch, boolean paused) {
        db.sql("UPDATE monitor_batch SET api_status=? WHERE id=?").params(paused ? "PAUSED" : "RUNNING",batch).update();
        db.sql("UPDATE monitor_task SET dispatched_at=NULL WHERE batch_id=? AND status IN ('PENDING','RETRY_WAIT')")
                .param(batch).update();
    }

    public void cancel(long batch) {
        db.sql("""
                UPDATE monitor_attempt a JOIN monitor_task t ON t.id=a.task_id
                SET a.status='FAILED',a.error_code='API_CANCELLED',a.finished_at=NOW(6)
                WHERE t.batch_id=? AND a.status='RUNNING'
                """).param(batch).update();
        db.sql("""
                UPDATE monitor_task SET status='CANCELLED',outcome_code='API_CANCELLED',completed_at=NOW(6),
                    lease_token=NULL,lease_expires_at=NULL,next_retry_at=NULL WHERE batch_id=?
                    AND status IN ('PENDING','RUNNING','RETRY_WAIT')
                """).param(batch).update();
        terminal(batch,"CANCELLED",LocalDateTime.now(BusinessTime.OFFSET));
    }

    public List<ApiBatchProgress> progress(long enterprise, long brand, boolean plans, Long id) {
        return db.sql("""
                WITH recent AS (
                    SELECT id FROM monitor_batch WHERE enterprise_id=:enterprise AND brand_id=:brand
                        AND api_status IN ('CANCELLED','FAILED','SUCCEEDED','PARTIAL')
                        AND (plan_id IS NOT NULL)=:plans ORDER BY id DESC LIMIT 10
                )
                SELECT b.id AS batch_id,b.plan_id,b.api_status AS status,COALESCE(m.status='PAUSED',FALSE) AS plan_paused,
                    b.created_at,COUNT(*) AS total,SUM(t.status='SUCCEEDED') AS succeeded,SUM(t.status='FAILED') AS failed,
                    SUM(t.status='RUNNING') AS running,SUM(t.status='RETRY_WAIT') AS retrying,
                    SUM(t.status='CANCELLED') AS cancelled,MAX(r.id) AS report_id
                FROM monitor_batch b JOIN monitor_task t ON t.batch_id=b.id AND t.enterprise_id=b.enterprise_id AND t.brand_id=b.brand_id
                LEFT JOIN monitor_plan m ON m.id=b.plan_id AND m.enterprise_id=b.enterprise_id AND m.brand_id=b.brand_id
                LEFT JOIN baseline_report r ON r.batch_id=b.id AND r.enterprise_id=b.enterprise_id AND r.brand_id=b.brand_id
                WHERE b.enterprise_id=:enterprise AND b.brand_id=:brand AND b.api_status IS NOT NULL
                  AND ((:id IS NULL AND (b.plan_id IS NOT NULL)=:plans
                       AND (b.api_status IN ('PENDING','RUNNING','PAUSED') OR b.id IN (SELECT id FROM recent))) OR b.id=:id)
                GROUP BY b.id,m.status
                ORDER BY (b.api_status IN ('PENDING','RUNNING','PAUSED')) DESC,b.id DESC
                """).param("enterprise",enterprise).param("brand",brand).param("plans",plans).param("id",id)
                .query(ApiBatchProgress.class).list();
    }
}
