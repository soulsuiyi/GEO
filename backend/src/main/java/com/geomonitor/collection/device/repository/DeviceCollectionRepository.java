package com.geomonitor.collection.device.repository;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.collection.device.repository.projection.DeviceBatchRow;
import com.geomonitor.collection.device.repository.projection.DeviceBatchTaskRow;
import com.geomonitor.collection.device.repository.projection.DeviceCaptureCitationRow;
import com.geomonitor.collection.device.repository.projection.DeviceTaskCandidateRow;
import com.geomonitor.collection.device.repository.projection.DeviceTaskLeaseRow;
import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.repository.PageQueries;
import com.geomonitor.common.repository.projection.PageRows;

/** 真实端任务底账。修改操作由服务层在同一个企业锁事务内编排。 */
@Repository
@Profile("mysql")
public class DeviceCollectionRepository {
    private static final String SESSION_JOINS = """
            FROM collection_account_brand g
            JOIN collection_account a ON a.enterprise_id=g.enterprise_id AND a.id=g.account_id
            JOIN collection_account_session s ON s.enterprise_id=a.enterprise_id AND s.account_id=a.id
            JOIN collection_device d ON d.enterprise_id=s.enterprise_id AND d.id=s.device_id
            JOIN platform_channel c ON c.id=s.channel_id AND c.platform_id=a.platform_id
            JOIN platform p ON p.id=c.platform_id
            """;
    private static final String READY_SESSION = """
            WHERE g.enterprise_id=:enterprise AND a.status='ACTIVE'
              AND s.login_status IN ('MANUAL_CONFIRMED','VERIFIED') AND s.disabled_at IS NULL
              AND d.status='ENABLED' AND d.device_type=c.device_type AND d.agent_credential_hash IS NOT NULL
              AND c.source_layer='REAL'
            """;
    private final JdbcClient db;

    public DeviceCollectionRepository(JdbcClient db) {
        this.db = db;
    }

    public boolean eligible(long enterprise, long brand, long channel, Long session) {
        return db.sql("SELECT EXISTS(SELECT 1 " + SESSION_JOINS + READY_SESSION + """
                 AND g.brand_id=:brand AND c.id=:channel
                 AND ((:session IS NULL AND c.enabled=TRUE AND p.enabled=TRUE AND c.adapter_code IS NOT NULL)
                     OR s.id=:session))
                """).param("enterprise", enterprise).param("brand", brand).param("channel", channel)
                .param("session", session).query(Boolean.class).single();
    }

    public void enqueue(long enterprise, long brand, long batch, long question, long channel, String snapshot, String adapterCode) {
        db.sql("""
                INSERT INTO monitor_task(enterprise_id,brand_id,batch_id,question_id,channel_id,round_no,scheduled_at,query_params,adapter_code)
                VALUES (?,?,?,?,?,1,CURRENT_TIMESTAMP(6),?,?)
                """).params(enterprise, brand, batch, question, channel, snapshot, adapterCode).update();
    }

    public List<DeviceBatchTaskRow> tasks(long enterprise, long brand, long batch) {
        return db.sql("""
                SELECT t.id AS task_id,t.question_id,t.query_params->>'$.question' AS question,
                       p.code AS platform_code,c.code AS channel_code,
                       t.status,t.outcome_code,r.id AS result_id,r.capture_method,
                       (SELECT a.diagnostic_code FROM monitor_attempt a WHERE a.task_id=t.id
                           ORDER BY a.attempt_no DESC LIMIT 1) AS diagnostic
                FROM monitor_task t JOIN platform_channel c ON c.id=t.channel_id
                JOIN platform p ON p.id=c.platform_id
                LEFT JOIN monitor_result r ON r.task_id=t.id AND r.enterprise_id=t.enterprise_id AND r.brand_id=t.brand_id
                WHERE t.enterprise_id=? AND t.brand_id=? AND t.batch_id=? AND c.device_type IS NOT NULL
                ORDER BY t.id
                """).params(enterprise, brand, batch).query(DeviceBatchTaskRow.class).list();
    }

    public List<DeviceBatchRow> batches(long enterprise, long brand) {
        return db.sql("""
                SELECT b.id,b.created_at,COUNT(*) AS total,
                    SUM(t.status='SUCCEEDED') AS succeeded,SUM(t.status='FAILED') AS failed,
                    MAX(c.code='WEB' AND b.platform_snapshot->>'$.mode'='REAL_DEVICE') AS web
                FROM monitor_batch b JOIN monitor_task t ON t.batch_id=b.id
                    AND t.enterprise_id=b.enterprise_id AND t.brand_id=b.brand_id
                JOIN platform_channel c ON c.id=t.channel_id
                WHERE b.enterprise_id=? AND b.brand_id=? AND b.platform_snapshot->>'$.mode' IN ('REAL_DEVICE','REAL_MANUAL')
                GROUP BY b.id,b.created_at ORDER BY b.id DESC LIMIT 20
                """).params(enterprise, brand).query(DeviceBatchRow.class).list();
    }

    public PageRows<DeviceBatchRow> batchPage(long enterprise, long brand, PageRequest page) {
        return PageQueries.select(db, "b.id,b.created_at,b.total,b.succeeded,b.failed,b.web", """
                FROM (
                    SELECT b.id,b.created_at,COUNT(*) AS total,
                        SUM(t.status='SUCCEEDED') AS succeeded,SUM(t.status='FAILED') AS failed,
                        MAX(c.code='WEB' AND b.platform_snapshot->>'$.mode'='REAL_DEVICE') AS web
                    FROM monitor_batch b JOIN monitor_task t ON t.batch_id=b.id
                        AND t.enterprise_id=b.enterprise_id AND t.brand_id=b.brand_id
                    JOIN platform_channel c ON c.id=t.channel_id
                    WHERE b.enterprise_id=:enterprise AND b.brand_id=:brand
                        AND b.platform_snapshot->>'$.mode' IN ('REAL_DEVICE','REAL_MANUAL')
                    GROUP BY b.id,b.created_at
                ) b
                """, "ORDER BY b.id DESC", Map.of("enterprise", enterprise, "brand", brand),
                page, DeviceBatchRow.class);
    }

    public Optional<String> answer(long enterprise, long brand, long batch, long result) {
        return db.sql("""
                SELECT r.answer_full_text FROM monitor_result r
                JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id AND t.brand_id=r.brand_id
                JOIN platform_channel c ON c.id=t.channel_id
                WHERE r.enterprise_id=? AND r.brand_id=? AND t.batch_id=? AND r.id=?
                    AND r.source_layer='REAL' AND c.device_type IS NOT NULL
                """).params(enterprise, brand, batch, result).query(String.class).optional();
    }

    public List<DeviceCaptureCitationRow> citations(long result) {
        return db.sql("""
                SELECT source_url AS url,cited_snippet AS snippet,origin,verification_status FROM monitor_citation
                WHERE result_id=? ORDER BY sequence_no
                """).param(result).query(DeviceCaptureCitationRow.class).list();
    }

    public boolean hasScreenshot(long enterprise, long brand, long result) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM monitor_result_file l JOIN file_asset f ON f.id=l.file_id
                    AND f.enterprise_id=l.enterprise_id AND f.brand_id=l.brand_id
                    WHERE l.enterprise_id=? AND l.brand_id=? AND l.result_id=?
                    AND f.status='READY' AND f.content_type='image/png' AND f.inline_content IS NOT NULL)
                """).params(enterprise, brand, result).query(Boolean.class).single();
    }

    public Optional<byte[]> screenshot(long enterprise, long brand, long result) {
        return db.sql("""
                SELECT f.inline_content FROM monitor_result_file l JOIN file_asset f ON f.id=l.file_id
                    AND f.enterprise_id=l.enterprise_id AND f.brand_id=l.brand_id
                WHERE l.enterprise_id=? AND l.brand_id=? AND l.result_id=?
                    AND f.status='READY' AND f.content_type='image/png' AND f.inline_content IS NOT NULL
                ORDER BY f.id LIMIT 1
                """).params(enterprise, brand, result).query((rs, row) -> rs.getBytes(1)).optional();
    }

    /** 附件和结果在同一事务内保存，失败时整次回写可重试。 */
    public void saveScreenshot(long enterprise, long brand, long result, byte[] png) {
        long file = saveScreenshotFile(enterprise, brand, png);
        linkScreenshot(enterprise, brand, result, file);
    }

    public long saveScreenshotFile(long enterprise, long brand, byte[] png) {
        var key = new GeneratedKeyHolder();
        byte[] objectKey = ("captures/" + UUID.randomUUID() + ".png").getBytes(StandardCharsets.UTF_8);
        db.sql("""
                INSERT INTO file_asset(enterprise_id,brand_id,object_key,display_name,content_type,size_bytes,inline_content)
                VALUES (:enterprise,:brand,:key,'capture.png','image/png',:size,:png)
                """).param("enterprise", enterprise).param("brand", brand).param("key", objectKey)
                .param("size", png.length).param("png", png).update(key, "id");
        return key.getKey().longValue();
    }

    public void linkScreenshot(long enterprise, long brand, long result, long file) {
        db.sql("INSERT INTO monitor_result_file(enterprise_id,brand_id,result_id,file_id) VALUES (?,?,?,?)")
                .params(enterprise, brand, result, file).update();
    }

    public Optional<byte[]> screenshotFile(long enterprise, long brand, long file) {
        return db.sql("""
                SELECT inline_content FROM file_asset WHERE enterprise_id=? AND brand_id=? AND id=?
                    AND status='READY' AND content_type='image/png' AND inline_content IS NOT NULL
                """).params(enterprise, brand, file).query((rs, row) -> rs.getBytes(1)).optional();
    }

    public Optional<DeviceTaskCandidateRow> candidate(long enterprise, long device, String platform,
                                                     String channel, String sessionRef, String adapterCode) {
        return db.sql("""
                SELECT t.id AS task_id,t.batch_id,a.id AS account_id,s.id AS session_id,p.code AS platform_code,
                       c.code AS channel_code,s.session_ref,
                       JSON_UNQUOTE(JSON_EXTRACT(t.query_params,'$.question')) AS question
                """ + SESSION_JOINS + """
                JOIN monitor_task t ON t.enterprise_id=g.enterprise_id AND t.brand_id=g.brand_id AND t.channel_id=c.id
                JOIN brand b ON b.enterprise_id=t.enterprise_id AND b.id=t.brand_id AND b.status='ACTIVE'
                """ + READY_SESSION + """
                 AND d.id=:device AND (d.lease_expires_at IS NULL OR d.lease_expires_at<=CURRENT_TIMESTAMP(6))
                 AND t.status IN ('PENDING','RETRY_WAIT','PAUSED')
                 AND c.enabled=TRUE AND p.enabled=TRUE AND c.adapter_code=t.adapter_code
                 AND (:adapter IS NULL OR t.adapter_code=:adapter)
                 AND COALESCE(t.next_retry_at,t.scheduled_at)<=CURRENT_TIMESTAMP(6)
                 AND (:platform IS NULL OR p.code=:platform) AND (:channel IS NULL OR c.code=:channel)
                 AND (:ref IS NULL OR s.session_ref=:ref)
                ORDER BY t.scheduled_at,t.id,s.id LIMIT 1 FOR UPDATE
                """).param("enterprise", enterprise).param("device", device).param("platform", platform)
                .param("channel", channel).param("ref", sessionRef).param("adapter", adapterCode)
                .query(DeviceTaskCandidateRow.class).optional();
    }

    /** 清除超时尝试，已达到重试上限的任务直接失败。 */
    public void expire(long enterprise, int maxAttempts) {
        db.sql("""
                UPDATE monitor_task t JOIN monitor_attempt m ON m.task_id=t.id AND m.status='RUNNING'
                SET m.status='EXPIRED',m.finished_at=CURRENT_TIMESTAMP(6),m.error_code='LEASE_EXPIRED',
                    m.duration_ms=TIMESTAMPDIFF(MICROSECOND,m.started_at,CURRENT_TIMESTAMP(6)) DIV 1000,
                    t.status=IF(m.attempt_no>=?,'FAILED','RETRY_WAIT'),
                    t.completed_at=IF(m.attempt_no>=?,CURRENT_TIMESTAMP(6),NULL),
                    t.outcome_code='LEASE_EXPIRED',t.next_retry_at=CURRENT_TIMESTAMP(6),
                    t.lease_token=NULL,t.lease_expires_at=NULL
                WHERE t.enterprise_id=? AND t.status='RUNNING' AND t.lease_expires_at<=CURRENT_TIMESTAMP(6)
                    AND m.collection_session_id IS NOT NULL
                """).params(maxAttempts, maxAttempts, enterprise).update();
    }

    public LocalDateTime claim(long enterprise, long device, DeviceTaskCandidateRow task, String token, int seconds) {
        db.sql("""
                UPDATE monitor_task SET status='RUNNING',lease_token=UUID_TO_BIN(?),
                    lease_expires_at=TIMESTAMPADD(SECOND,?,CURRENT_TIMESTAMP(6)),
                    dispatched_at=CURRENT_TIMESTAMP(6),started_at=COALESCE(started_at,CURRENT_TIMESTAMP(6)),next_retry_at=NULL
                WHERE id=? AND enterprise_id=?
                """).params(token, seconds, task.taskId(), enterprise).update();
        LocalDateTime expires = db.sql("SELECT lease_expires_at FROM monitor_task WHERE id=?")
                .param(task.taskId()).query(LocalDateTime.class).single();
        db.sql("UPDATE collection_device SET lease_token=UUID_TO_BIN(?),lease_expires_at=? WHERE id=? AND enterprise_id=?")
                .params(token, expires, device, enterprise).update();
        int sequence = db.sql("SELECT COALESCE(MAX(attempt_no),0)+1 FROM monitor_attempt WHERE task_id=?")
                .param(task.taskId()).query(Integer.class).single();
        db.sql("""
                INSERT INTO monitor_attempt(task_id,attempt_no,device_id,status,started_at,collection_account_id,collection_session_id)
                VALUES (?,?,?,'RUNNING',CURRENT_TIMESTAMP(6),?,?)
                """).params(task.taskId(), sequence, device, task.accountId(), task.sessionId()).update();
        return expires;
    }

    public Optional<DeviceTaskLeaseRow> lease(long enterprise, long device, long task, String token) {
        return db.sql("""
                SELECT t.id AS task_id,t.brand_id,t.batch_id,m.id AS attempt_id,m.attempt_no,
                       m.collection_account_id AS account_id,m.collection_session_id AS session_id,
                       t.channel_id,t.status,(t.lease_expires_at>CURRENT_TIMESTAMP(6)) AS lease_valid
                FROM monitor_task t JOIN monitor_attempt m ON m.task_id=t.id
                WHERE t.enterprise_id=? AND t.id=? AND m.device_id=? AND t.lease_token=UUID_TO_BIN(?)
                    AND m.collection_session_id IS NOT NULL
                    AND m.attempt_no=(SELECT MAX(latest.attempt_no) FROM monitor_attempt latest WHERE latest.task_id=t.id)
                """).params(enterprise, task, device, token).query(DeviceTaskLeaseRow.class).optional();
    }

    public long saveResult(long enterprise, DeviceTaskLeaseRow lease, String answer, String model) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_result(enterprise_id,brand_id,task_id,source_layer,capture_method,question_snapshot,
                    standard_answer_snapshot,fact_versions_snapshot,sampling_snapshot,answer_full_text,model_version,captured_at)
                SELECT enterprise_id,brand_id,id,'REAL','AUTOMATED',query_params->>'$.question',
                    IF(JSON_TYPE(query_params->'$.standardAnswer')='NULL',NULL,query_params->>'$.standardAnswer'),
                    query_params->'$.facts',
                    JSON_OBJECT('channelId',channel_id,'deviceSessionId',?),?,?,CURRENT_TIMESTAMP(6)
                FROM monitor_task WHERE enterprise_id=? AND id=?
                """).param(lease.sessionId()).param(answer).param(model).param(enterprise)
                .param(lease.taskId()).update(key, "id");
        return key.getKey().longValue();
    }

    public long resultId(long enterprise, long task) {
        return db.sql("SELECT id FROM monitor_result WHERE enterprise_id=? AND task_id=?")
                .params(enterprise, task).query(Long.class).single();
    }

    public void finish(long enterprise, long device, DeviceTaskLeaseRow lease, String token,
                       String taskStatus, String attemptStatus, String outcome, String diagnostic) {
        db.sql("""
                UPDATE monitor_attempt SET status=?,error_code=?,diagnostic_code=?,finished_at=CURRENT_TIMESTAMP(6),
                    duration_ms=TIMESTAMPDIFF(MICROSECOND,started_at,CURRENT_TIMESTAMP(6)) DIV 1000 WHERE id=?
                """).param(attemptStatus).param("SUCCEEDED".equals(attemptStatus) ? null : outcome)
                .param(diagnostic).param(lease.attemptId()).update();
        db.sql("""
                UPDATE monitor_task SET status=:status,outcome_code=:outcome,
                    completed_at=IF(:status IN ('SUCCEEDED','FAILED','CANCELLED'),CURRENT_TIMESTAMP(6),NULL),
                    next_retry_at=IF(:status='RETRY_WAIT',TIMESTAMPADD(SECOND,15,CURRENT_TIMESTAMP(6)),NULL),
                    lease_expires_at=CURRENT_TIMESTAMP(6),
                    lease_token=IF(:status='SUCCEEDED',lease_token,NULL)
                WHERE enterprise_id=:enterprise AND id=:id
                """).param("status", taskStatus).param("outcome", outcome)
                .param("enterprise", enterprise).param("id", lease.taskId()).update();
        db.sql("""
                UPDATE collection_device SET lease_token=NULL,lease_expires_at=NULL
                WHERE enterprise_id=? AND id=? AND lease_token=UUID_TO_BIN(?)
                """).params(enterprise, device, token).update();
    }
}
