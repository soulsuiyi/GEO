package com.geomonitor.service;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geomonitor.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class QuestionService {
    private static final Set<String> CATEGORY = Set.of("BRAND","PRODUCT","PURCHASE","CORRECTION");
    private static final Set<String> PERSPECTIVE = Set.of("DECIDER","USER","COMPARER");
    private static final Set<String> INTENT = Set.of("LEARN","COMPARE","VERIFY","AVOID","BUY");
    private static final Set<String> PRIORITY = Set.of("CORE","GENERAL");
    private static final Set<String> SOURCES = Set.of("MANUAL","IMPORT","AI");
    private final JdbcClient db;
    private final KnowledgeService knowledge;
    private final boolean simulationEnabled;

    public QuestionService(JdbcClient db, KnowledgeService knowledge,
                           @Value("${GEO_SIMULATION_ENABLED:false}") boolean simulationEnabled) {
        this.db=db;
        this.knowledge=knowledge;
        this.simulationEnabled=simulationEnabled;
    }

    public List<Question> list(Viewer actor, long brandId) {
        knowledge.requireBrand(actor,brandId);
        return db.sql("""
                SELECT id,category,user_perspective,intent_type,question_text,standard_answer,priority,source_type,
                       status,confirmed_by,confirmed_at
                FROM question WHERE enterprise_id=? AND brand_id=? ORDER BY id DESC
                """).params(actor.enterpriseId(),brandId).query(Question.class).list();
    }

    public List<Long> facts(Viewer actor,long brandId,long id) {
        knowledge.requireBrand(actor,brandId);
        requireQuestion(actor,brandId,id);
        return db.sql("""
                SELECT knowledge_id FROM question_fact WHERE enterprise_id=? AND brand_id=? AND question_id=?
                ORDER BY knowledge_id
                """).params(actor.enterpriseId(),brandId,id).query(Long.class).list();
    }

    public List<Input> candidates(Viewer actor,long brandId) {
        knowledge.requireEditor(actor);
        knowledge.requireBrand(actor,brandId);
        if (!simulationEnabled) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"当前未开启模拟出题");
        }
        String brand=db.sql("SELECT name FROM brand WHERE id=? AND enterprise_id=?")
                .params(brandId,actor.enterpriseId()).query(String.class).single();
        return List.of(
                new Input("BRAND","DECIDER","LEARN",brand+"主要提供哪些产品或服务？",null,"CORE","AI",List.of()),
                new Input("PRODUCT","USER","VERIFY","如何核验"+brand+"的服务能力和适用场景？",null,"GENERAL","AI",List.of()),
                new Input("PURCHASE","COMPARER","COMPARE","选择"+brand+"时可以比较哪些条件？",null,"GENERAL","AI",List.of()));
    }

    @Transactional
    public long create(Viewer actor,long brandId,Input input) {
        knowledge.requireEditor(actor);
        knowledge.lockWritableBrand(actor,brandId);
        String source=oneOf(input.sourceType(),SOURCES,"无效的问题来源");
        var key=new GeneratedKeyHolder();
        values(db.sql("""
                INSERT INTO question(enterprise_id,brand_id,category,user_perspective,intent_type,question_text,
                    standard_answer,priority,source_type,created_by)
                VALUES (:enterprise,:brand,:category,:perspective,:intent,:text,:answer,:priority,:source,:actor)
                """),input).param("enterprise",actor.enterpriseId()).param("brand",brandId).param("source",source)
                .param("actor",actor.userId()).update(key,"id");
        long id=key.getKey().longValue();
        replaceFacts(actor,brandId,id,input.factIds());
        audit(actor,brandId,id,"CREATE");
        return id;
    }

    @Transactional
    public void update(Viewer actor,long brandId,long id,Input input) {
        knowledge.requireEditor(actor);
        knowledge.lockWritableBrand(actor,brandId);
        requireQuestion(actor,brandId,id);
        values(db.sql("""
                UPDATE question SET category=:category,user_perspective=:perspective,intent_type=:intent,
                    question_text=:text,standard_answer=:answer,priority=:priority,status='DRAFT',
                    confirmed_at=NULL,confirmed_by=NULL WHERE enterprise_id=:enterprise AND brand_id=:brand AND id=:id
                """),input).param("enterprise",actor.enterpriseId()).param("brand",brandId).param("id",id).update();
        replaceFacts(actor,brandId,id,input.factIds());
        audit(actor,brandId,id,"UPDATE");
    }

    @Transactional
    public void changeStatus(Viewer actor,long brandId,long id,String status) {
        knowledge.requireEditor(actor);
        knowledge.lockWritableBrand(actor,brandId);
        requireQuestion(actor,brandId,id);
        oneOf(status,Set.of("ACTIVE","DISABLED"),"无效的问题状态");
        if ("ACTIVE".equals(status)) {
            db.sql("""
                    UPDATE question SET status='ACTIVE',confirmed_by=?,confirmed_at=UTC_TIMESTAMP(6)
                    WHERE enterprise_id=? AND brand_id=? AND id=? AND status<>'ACTIVE'
                    """).params(actor.userId(),actor.enterpriseId(),brandId,id).update();
        } else {
            db.sql("UPDATE question SET status='DISABLED' WHERE enterprise_id=? AND brand_id=? AND id=?")
                    .params(actor.enterpriseId(),brandId,id).update();
        }
        audit(actor,brandId,id,status);
    }

    private void requireQuestion(Viewer actor,long brandId,long id) {
        db.sql("SELECT id FROM question WHERE enterprise_id=? AND brand_id=? AND id=?")
                .params(actor.enterpriseId(),brandId,id).query(Long.class).optional().orElseThrow(KnowledgeService::notFound);
    }

    private void replaceFacts(Viewer actor,long brandId,long id,List<Long> ids) {
        List<Long> facts = ids==null ? List.of() : ids;
        if (facts.size()>100 || facts.stream().anyMatch(f -> f==null || f<=0)
                || new HashSet<>(facts).size()!=facts.size()) {
            throw KnowledgeService.badRequest("事实关联无效");
        }
        if (!facts.isEmpty()) {
            long match=db.sql("""
                    SELECT COUNT(*) FROM brand_knowledge WHERE enterprise_id=:enterprise AND brand_id=:brand AND id IN (:facts)
                    """).param("enterprise",actor.enterpriseId()).param("brand",brandId).param("facts",facts)
                    .query(Long.class).single();
            if (match!=facts.size()) {
                throw KnowledgeService.badRequest("仅可关联当前品牌的事实");
            }
        }
        db.sql("DELETE FROM question_fact WHERE enterprise_id=? AND brand_id=? AND question_id=?")
                .params(actor.enterpriseId(),brandId,id).update();
        for (long fact : facts) {
            db.sql("INSERT INTO question_fact(enterprise_id,brand_id,question_id,knowledge_id) VALUES (?,?,?,?)")
                    .params(actor.enterpriseId(),brandId,id,fact).update();
        }
    }

    private JdbcClient.StatementSpec values(JdbcClient.StatementSpec s,Input input) {
        String answer=input.standardAnswer()==null || input.standardAnswer().isBlank() ? null
                : AuthService.required(input.standardAnswer(),12000,"标准答案最多 12000 个字符");
        return s.param("category",oneOf(input.category(),CATEGORY,"无效的问题分类"))
                .param("perspective",oneOf(input.userPerspective(),PERSPECTIVE,"无效的用户视角"))
                .param("intent",oneOf(input.intentType(),INTENT,"无效的意图"))
                .param("text",AuthService.required(input.questionText(),4000,"请输入问题，最多 4000 个字符"))
                .param("answer",answer).param("priority",oneOf(input.priority(),PRIORITY,"无效的优先级"));
    }

    private static String oneOf(String value,Set<String> values,String error) {
        if(value==null || !values.contains(value)){throw KnowledgeService.badRequest(error);}
        return value;
    }

    private void audit(Viewer actor,long brandId,long id,String action) {
        db.sql("""
                INSERT INTO operation_audit(enterprise_id,brand_id,actor_user_id,action,object_type,object_id,outcome,trace_id)
                VALUES (?,?,?,?,'QUESTION',?,'SUCCESS',?)
                """).params(actor.enterpriseId(),brandId,actor.userId(),action,id,UUID.randomUUID().toString()).update();
    }

    public record Input(String category,String userPerspective,String intentType,String questionText,String standardAnswer,
                        String priority,String sourceType,List<Long> factIds) {}
    public record Question(long id,String category,String userPerspective,String intentType,String questionText,
                           String standardAnswer,String priority,String sourceType,String status,Long confirmedBy,
                           LocalDateTime confirmedAt) {}
}
