package com.geomonitor.collection.manual.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.collection.manual.entity.ManualCaptureReview;
import com.geomonitor.collection.manual.repository.projection.ManualCaptureRow;
import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.repository.PageQueries;
import com.geomonitor.common.repository.projection.PageRows;

@Repository
@Profile("mysql")
public class ManualCaptureRepository {
    private final JdbcClient db;

    public ManualCaptureRepository(JdbcClient db) {
        this.db = db;
    }

    public long submit(long enterprise, long brand, long channel, long question, String snapshot, String answer,
                       String citations, Long screenshot, LocalDateTime captured, long actor) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO manual_capture_review(enterprise_id,brand_id,channel_id,question_id,question_snapshot,
                    answer,citations,screenshot_file_id,captured_at,submitted_by)
                VALUES (:enterprise,:brand,:channel,:question,:snapshot,:answer,:citations,:file,:captured,:actor)
                """).param("enterprise", enterprise).param("brand", brand).param("channel", channel).param("question", question)
                .param("snapshot", snapshot).param("answer", answer).param("citations", citations).param("file", screenshot)
                .param("captured", captured).param("actor", actor).update(key, "id");
        return key.getKey().longValue();
    }

    public List<ManualCaptureRow> list(long enterprise, long brand, String status) {
        return db.sql("""
                SELECT m.id,p.name AS platform,c.code AS channel_code,m.question_snapshot->>'$.question' AS question,
                       m.captured_at,m.status,m.review_note,m.batch_id,m.result_id
                FROM manual_capture_review m JOIN platform_channel c ON c.id=m.channel_id
                JOIN platform p ON p.id=c.platform_id
                WHERE m.enterprise_id=:enterprise AND m.brand_id=:brand AND (:status IS NULL OR m.status=:status)
                ORDER BY m.id DESC LIMIT 100
                """).param("enterprise", enterprise).param("brand", brand).param("status", status)
                .query(ManualCaptureRow.class).list();
    }

    public PageRows<ManualCaptureRow> page(long enterprise, long brand, String status, PageRequest page) {
        return PageQueries.select(db, """
                m.id,p.name AS platform,c.code AS channel_code,m.question_snapshot->>'$.question' AS question,
                m.captured_at,m.status,m.review_note,m.batch_id,m.result_id
                """, """
                FROM manual_capture_review m JOIN platform_channel c ON c.id=m.channel_id
                JOIN platform p ON p.id=c.platform_id
                WHERE m.enterprise_id=:enterprise AND m.brand_id=:brand AND (:status='' OR m.status=:status)
                """, "ORDER BY m.id DESC", Map.of("enterprise", enterprise, "brand", brand, "status", status),
                page, ManualCaptureRow.class);
    }

    public Optional<ManualCaptureReview> find(long enterprise, long brand, long id, boolean lock) {
        return db.sql("""
                SELECT id,enterprise_id,brand_id,channel_id,question_id,question_snapshot,answer,citations,
                       screenshot_file_id,captured_at,status,submitted_by,submitted_at,reviewed_by,reviewed_at,
                       review_note,batch_id,result_id
                FROM manual_capture_review WHERE enterprise_id=? AND brand_id=? AND id=?
                """ + (lock ? " FOR UPDATE" : "")).params(enterprise, brand, id)
                .query(ManualCaptureReview.class).optional();
    }

    public void decide(ManualCaptureReview item, String status, String note, long actor, Long batch, Long result) {
        db.sql("""
                UPDATE manual_capture_review SET status=:status,review_note=:note,reviewed_by=:actor,
                    reviewed_at=CURRENT_TIMESTAMP(6),batch_id=:batch,result_id=:result
                WHERE enterprise_id=:enterprise AND brand_id=:brand AND id=:id
                """).param("status", status).param("note", note).param("actor", actor).param("batch", batch)
                .param("result", result).param("enterprise", item.enterpriseId()).param("brand", item.brandId())
                .param("id", item.id()).update();
    }

    /** 审核通过才插入已完成任务，设备轮询不会领到一条人工采样任务。 */
    public long publishResult(ManualCaptureReview item, long batch) {
        var task = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_task(enterprise_id,brand_id,batch_id,question_id,channel_id,round_no,scheduled_at,
                    status,completed_at,outcome_code,query_params)
                VALUES (?,?,?,?,?,1,?,'SUCCEEDED',CURRENT_TIMESTAMP(6),'MANUAL_APPROVED',?)
                """).params(item.enterpriseId(), item.brandId(), batch, item.questionId(), item.channelId(),
                        item.capturedAt(), item.questionSnapshot()).update(task, "id");
        var result = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_result(enterprise_id,brand_id,task_id,source_layer,capture_method,question_snapshot,
                    standard_answer_snapshot,fact_versions_snapshot,sampling_snapshot,answer_full_text,captured_at)
                SELECT enterprise_id,brand_id,:task,'REAL','MANUAL',question_snapshot->>'$.question',
                    IF(JSON_TYPE(question_snapshot->'$.standardAnswer')='NULL',NULL,question_snapshot->>'$.standardAnswer'),
                    question_snapshot->'$.facts',JSON_OBJECT('manualCaptureId',id,'channelId',channel_id),answer,captured_at
                FROM manual_capture_review WHERE enterprise_id=:enterprise AND brand_id=:brand AND id=:id
                """).param("task", task.getKey().longValue()).param("enterprise", item.enterpriseId())
                .param("brand", item.brandId()).param("id", item.id()).update(result, "id");
        return result.getKey().longValue();
    }
}
