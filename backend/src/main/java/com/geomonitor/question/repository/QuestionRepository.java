package com.geomonitor.question.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.repository.PageQueries;
import com.geomonitor.common.repository.projection.PageRows;
import com.geomonitor.question.entity.Question;

@Repository
@Profile("mysql")
public class QuestionRepository {
    private final JdbcClient db;

    public QuestionRepository(JdbcClient db) {
        this.db = db;
    }

    public List<Question> list(long enterpriseId, long brandId) {
        return db.sql("""
                SELECT id,category,user_perspective,intent_type,question_text,standard_answer,priority,source_type,
                       status,confirmed_by,confirmed_at
                FROM question WHERE enterprise_id=? AND brand_id=? ORDER BY id DESC
                """).params(enterpriseId,brandId).query(Question.class).list();
    }

    public PageRows<Question> page(long enterprise, long brand, String category, String perspective,
                                   String intent, PageRequest page) {
        return PageQueries.select(db, """
                id,category,user_perspective,intent_type,question_text,standard_answer,priority,source_type,
                status,confirmed_by,confirmed_at
                """, """
                FROM question WHERE enterprise_id=:enterprise AND brand_id=:brand
                    AND (:category='' OR category=:category)
                    AND (:perspective='' OR user_perspective=:perspective)
                    AND (:intent='' OR intent_type=:intent)
                """, "ORDER BY id DESC", Map.of("enterprise", enterprise, "brand", brand,
                "category", category, "perspective", perspective, "intent", intent), page, Question.class);
    }

    public List<Long> factIds(long enterpriseId, long brandId, long id) {
        return db.sql("""
                SELECT knowledge_id FROM question_fact WHERE enterprise_id=? AND brand_id=? AND question_id=?
                ORDER BY knowledge_id
                """).params(enterpriseId,brandId,id).query(Long.class).list();
    }

    public long insert(long enterpriseId, long brandId, long userId, String source, String category, String perspective, String intent, String text, String answer, String priority) {
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO question(enterprise_id,brand_id,category,user_perspective,intent_type,question_text,
                    standard_answer,priority,source_type,created_by)
                VALUES (:enterprise,:brand,:category,:perspective,:intent,:text,:answer,:priority,:source,:actor)
                """)
                .param("category", category).param("perspective", perspective).param("intent", intent)
                .param("text", text).param("answer", answer).param("priority", priority).param("enterprise",enterpriseId).param("brand",brandId).param("source",source)
                .param("actor",userId).update(key,"id");
        return key.getKey().longValue();
    }

    public void update(long enterpriseId, long brandId, long id, String category, String perspective, String intent, String text, String answer, String priority) {
        db.sql("""
                UPDATE question SET category=:category,user_perspective=:perspective,intent_type=:intent,
                    question_text=:text,standard_answer=:answer,priority=:priority,status='DRAFT',
                    confirmed_at=NULL,confirmed_by=NULL WHERE enterprise_id=:enterprise AND brand_id=:brand AND id=:id
                """)
                .param("category", category).param("perspective", perspective).param("intent", intent)
                .param("text", text).param("answer", answer).param("priority", priority).param("enterprise",enterpriseId).param("brand",brandId).param("id",id).update();
    }

    public void enable(long enterpriseId, long brandId, long id, long userId) {
        db.sql("""
                    UPDATE question SET status='ACTIVE',confirmed_by=?,confirmed_at=CURRENT_TIMESTAMP(6)
                    WHERE enterprise_id=? AND brand_id=? AND id=? AND status<>'ACTIVE'
                    """).params(userId,enterpriseId,brandId,id).update();
    }

    public void disable(long enterpriseId, long brandId, long id) {
        db.sql("UPDATE question SET status='DISABLED' WHERE enterprise_id=? AND brand_id=? AND id=?")
                    .params(enterpriseId,brandId,id).update();
    }

    public Optional<Long> findId(long enterpriseId, long brandId, long id) {
        return db.sql("SELECT id FROM question WHERE enterprise_id=? AND brand_id=? AND id=?")
                .params(enterpriseId,brandId,id).query(Long.class).optional();
    }

    public long countFacts(long enterpriseId, long brandId, List<Long> facts) {
        return db.sql("""
                    SELECT COUNT(*) FROM brand_knowledge WHERE enterprise_id=:enterprise AND brand_id=:brand AND id IN (:facts)
                    """).param("enterprise",enterpriseId).param("brand",brandId).param("facts",facts)
                    .query(Long.class).single();
    }

    public void deleteFactLinks(long enterpriseId, long brandId, long id) {
        db.sql("DELETE FROM question_fact WHERE enterprise_id=? AND brand_id=? AND question_id=?")
                .params(enterpriseId,brandId,id).update();
    }

    public void insertFactLink(long enterpriseId, long brandId, long id, long fact) {
        db.sql("INSERT INTO question_fact(enterprise_id,brand_id,question_id,knowledge_id) VALUES (?,?,?,?)")
                    .params(enterpriseId,brandId,id,fact).update();
    }

    public void audit(long enterpriseId, long brandId, long userId, String action, long id, String traceId) {
        db.sql("""
                INSERT INTO operation_audit(enterprise_id,brand_id,actor_user_id,action,object_type,object_id,outcome,trace_id)
                VALUES (?,?,?,?,'QUESTION',?,'SUCCESS',?)
                """).params(enterpriseId,brandId,userId,action,id,traceId).update();
    }
}
