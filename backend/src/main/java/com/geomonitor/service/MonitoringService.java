package com.geomonitor.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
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
public class MonitoringService {
    private static final String RULE = "SIMULATION-V1";
    private static final TypeReference<List<Long>> IDS = new TypeReference<>() {};
    private final JdbcClient db;
    private final ObjectMapper json;
    private final KnowledgeService knowledge;
    private final boolean simulationEnabled;

    public MonitoringService(JdbcClient db, ObjectMapper json, KnowledgeService knowledge,
                             @Value("${GEO_SIMULATION_ENABLED:false}") boolean simulationEnabled) {
        this.db=db;
        this.json=json;
        this.knowledge=knowledge;
        this.simulationEnabled=simulationEnabled;
    }

    @Transactional
    public long diagnose(Viewer actor,long brandId) {
        ensureSimulation();
        knowledge.requireEditor(actor);
        knowledge.lockWritableBrand(actor,brandId);
        List<Question> questions=questions(actor.enterpriseId(),brandId);
        if (questions.isEmpty()) {
            throw KnowledgeService.conflict("请先确认并启用至少一个监测问题");
        }
        return run(actor.enterpriseId(),brandId,actor.userId(),null,"MANUAL",questions,channels());
    }

    public List<Report> reports(Viewer actor,long brandId) {
        knowledge.requireBrand(actor,brandId);
        return db.sql("""
                SELECT r.id,r.batch_id,b.plan_id,r.status,r.rule_version,r.created_at,r.metrics_snapshot
                FROM baseline_report r JOIN monitor_batch b ON b.id=r.batch_id
                  AND b.enterprise_id=r.enterprise_id AND b.brand_id=r.brand_id
                WHERE r.enterprise_id=? AND r.brand_id=? ORDER BY r.id DESC LIMIT 100
                """).params(actor.enterpriseId(),brandId).query(Report.class).list();
    }

    public Report report(Viewer actor,long brandId,long id) {
        knowledge.requireBrand(actor,brandId);
        return report(actor.enterpriseId(),brandId,id);
    }

    public List<Result> results(Viewer actor,long brandId,long id) {
        Report report=report(actor,brandId,id);
        return db.sql("""
                SELECT r.id,p.name AS platform,r.source_layer,r.question_snapshot,r.answer_full_text,r.captured_at,
                       ci.source_url,ci.cited_snippet
                FROM monitor_result r JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id
                     AND t.brand_id=r.brand_id
                JOIN platform_channel c ON c.id=t.channel_id JOIN platform p ON p.id=c.platform_id
                LEFT JOIN monitor_citation ci ON ci.result_id=r.id AND ci.sequence_no=1
                WHERE r.enterprise_id=? AND r.brand_id=? AND t.batch_id=? ORDER BY r.id
                """).params(actor.enterpriseId(),brandId,report.batchId()).query(Result.class).list();
    }

    public List<Trend> trends(Viewer actor,long brandId) {
        knowledge.requireBrand(actor,brandId);
        return db.sql("""
                SELECT DATE(r.captured_at) AS day,p.name AS platform,r.source_layer,
                    COUNT(DISTINCT t.question_id) AS samples,
                    COUNT(DISTINCT CASE WHEN a.mentioned THEN t.question_id END) AS mentioned,
                    COUNT(DISTINCT CASE WHEN a.recommended THEN t.question_id END) AS recommended
                FROM monitor_result r JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id
                     AND t.brand_id=r.brand_id
                JOIN platform_channel c ON c.id=t.channel_id JOIN platform p ON p.id=c.platform_id
                JOIN result_assessment a ON a.result_id=r.id AND a.rule_version=?
                WHERE r.enterprise_id=? AND r.brand_id=? AND r.captured_at>=UTC_DATE()-INTERVAL 29 DAY
                GROUP BY DATE(r.captured_at),p.name,r.source_layer ORDER BY day DESC,p.name,r.source_layer
                """).params(RULE,actor.enterpriseId(),brandId).query(Trend.class).list();
    }

    public List<Gap> gaps(Viewer actor,long brandId,long reportId) {
        Report report=report(actor,brandId,reportId);
        return db.sql("""
                SELECT g.id,g.result_id,g.gap_type,g.description,g.evidence_excerpt
                FROM gap_finding g JOIN monitor_result r ON r.id=g.result_id
                JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id AND t.brand_id=r.brand_id
                WHERE r.enterprise_id=? AND r.brand_id=? AND t.batch_id=? ORDER BY g.id DESC
                """).params(actor.enterpriseId(),brandId,report.batchId()).query(Gap.class).list();
    }

    @Transactional
    public void addGap(Viewer actor,long brandId,long reportId,GapInput input) {
        if (!List.of("ENTERPRISE_ADMIN","OPERATOR","REVIEWER").contains(actor.role())) {
            throw AuthService.forbidden();
        }
        knowledge.lockWritableBrand(actor,brandId);
        Report report=report(actor,brandId,reportId);
        if (input.gapType()==null || !Set.of("NOT_SEEN","NOT_UNDERSTOOD","NOT_TRUSTED","NOT_ANSWERED").contains(input.gapType())) {
            throw KnowledgeService.badRequest("无效的缺口分类");
        }
        String description=AuthService.required(input.description(),4000,"请填写缺口说明");
        String evidence=AuthService.required(input.evidenceExcerpt(),4000,"请填写证据摘录");
        String answer=db.sql("""
                SELECT r.answer_full_text FROM monitor_result r JOIN monitor_task t ON t.id=r.task_id
                AND t.enterprise_id=r.enterprise_id AND t.brand_id=r.brand_id
                WHERE r.id=? AND r.enterprise_id=? AND r.brand_id=? AND t.batch_id=?
                """).params(input.resultId(),actor.enterpriseId(),brandId,report.batchId()).query(String.class)
                .optional().orElseThrow(KnowledgeService::notFound);
        if (!answer.contains(evidence)) throw KnowledgeService.badRequest("证据摘录须来自该回答原文");
        db.sql("""
                INSERT INTO gap_finding(result_id,gap_type,description,evidence_excerpt,created_by) VALUES (?,?,?,?,?)
                """).params(input.resultId(),input.gapType(),description,evidence,actor.userId()).update();
    }

    public List<Plan> plans(Viewer actor,long brandId) {
        knowledge.requireBrand(actor,brandId);
        return db.sql("""
                SELECT id,name,source_report_id,interval_days,status,next_run_at
                FROM monitor_plan WHERE enterprise_id=? AND brand_id=? ORDER BY id DESC
                """).params(actor.enterpriseId(),brandId).query(Plan.class).list();
    }

    @Transactional
    public long createPlan(Viewer actor,long brandId,PlanInput input) {
        ensureSimulation();
        knowledge.requireEditor(actor);
        knowledge.lockWritableBrand(actor,brandId);
        if (input.intervalDays()<1 || input.intervalDays()>30) {
            throw KnowledgeService.badRequest("执行间隔须为 1 至 30 天");
        }
        String name=AuthService.required(input.name(),150,"请输入计划名称");
        var questionIds=questions(actor.enterpriseId(),brandId).stream().map(Question::id).toList();
        var channelIds=channels().stream().map(Channel::id).toList();
        if (input.sourceReportId()!=null) {
            Report source=report(actor.enterpriseId(),brandId,input.sourceReportId());
            if (!"READY".equals(source.status())) {
                throw KnowledgeService.conflict("报告尚未完成");
            }
            var sourceQuestions=db.sql("""
                    SELECT DISTINCT question_id FROM monitor_task
                    WHERE enterprise_id=? AND brand_id=? AND batch_id=?
                    """).params(actor.enterpriseId(),brandId,source.batchId()).query(Long.class).list();
            var sourceChannels=db.sql("""
                    SELECT DISTINCT channel_id FROM monitor_task
                    WHERE enterprise_id=? AND brand_id=? AND batch_id=?
                    """).params(actor.enterpriseId(),brandId,source.batchId()).query(Long.class).list();
            questionIds=questionIds.stream().filter(sourceQuestions::contains).toList();
            channelIds=channelIds.stream().filter(sourceChannels::contains).toList();
        }
        if (questionIds.isEmpty() || channelIds.isEmpty()) {
            throw KnowledgeService.conflict("没有仍启用的问题或渠道");
        }
        var key=new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_plan(enterprise_id,brand_id,name,source_report_id,question_ids,channel_ids,
                    interval_days,next_run_at,created_by)
                VALUES (:enterprise,:brand,:name,:report,:questions,:channels,:interval,:next,:actor)
                """).param("enterprise",actor.enterpriseId()).param("brand",brandId).param("name",name)
                .param("report",input.sourceReportId()).param("questions",write(questionIds)).param("channels",write(channelIds))
                .param("interval",input.intervalDays()).param("next",now().plusDays(input.intervalDays()))
                .param("actor",actor.userId()).update(key,"id");
        return key.getKey().longValue();
    }

    @Transactional
    public void changePlan(Viewer actor,long brandId,long id,String status) {
        knowledge.requireEditor(actor);
        knowledge.lockWritableBrand(actor,brandId);
        if (!"ACTIVE".equals(status) && !"PAUSED".equals(status)) {
            throw KnowledgeService.badRequest("无效的计划状态");
        }
        plan(actor.enterpriseId(),brandId,id);
        db.sql("UPDATE monitor_plan SET status=? WHERE enterprise_id=? AND brand_id=? AND id=?")
                .params(status,actor.enterpriseId(),brandId,id).update();
    }

    @Transactional
    public long runNow(Viewer actor,long brandId,long id) {
        ensureSimulation();
        knowledge.requireEditor(actor);
        knowledge.lockWritableBrand(actor,brandId);
        return runPlan(actor.enterpriseId(),brandId,id,actor.userId(),false);
    }

    public List<DuePlan> duePlans() {
        if (!simulationEnabled) return List.of();
        return db.sql("""
                SELECT p.id,p.enterprise_id,p.brand_id,p.created_by FROM monitor_plan p
                JOIN brand b ON b.enterprise_id=p.enterprise_id AND b.id=p.brand_id AND b.status='ACTIVE'
                JOIN enterprise e ON e.id=b.enterprise_id AND e.status='ACTIVE'
                WHERE p.status='ACTIVE' AND p.next_run_at<=UTC_TIMESTAMP(6)
                ORDER BY p.next_run_at LIMIT 12
                """).query(DuePlan.class).list();
    }

    @Transactional
    public void runDue(DuePlan due) {
        ensureSimulation();
        var brand=db.sql("""
                SELECT b.id FROM brand b JOIN enterprise e ON e.id=b.enterprise_id AND e.status='ACTIVE'
                WHERE b.id=? AND b.enterprise_id=? AND b.status='ACTIVE' FOR UPDATE
                """).params(due.brandId(),due.enterpriseId()).query(Long.class).optional();
        if (brand.isPresent()) runPlan(due.enterpriseId(),due.brandId(),due.id(),due.createdBy(),true);
    }

    private long runPlan(long enterprise,long brand,long id,long actor,boolean scheduled) {
        StoredPlan plan=plan(enterprise,brand,id);
        if (!"ACTIVE".equals(plan.status())) {
            if (scheduled) return 0;
            throw KnowledgeService.conflict("请先启用计划");
        }
        if (scheduled && plan.nextRunAt().isAfter(now())) return 0;
        var questionIds=read(plan.questionIds());
        var channelIds=read(plan.channelIds());
        List<Question> questions=questions(enterprise,brand).stream().filter(q->questionIds.contains(q.id())).toList();
        List<Channel> channels=channels().stream().filter(c->channelIds.contains(c.id())).toList();
        db.sql("UPDATE monitor_plan SET next_run_at=? WHERE id=? AND enterprise_id=? AND brand_id=?")
                .params(now().plusDays(plan.intervalDays()),id,enterprise,brand).update();
        if (questions.isEmpty() || channels.isEmpty()) {
            if (scheduled) return 0;
            throw KnowledgeService.conflict("计划中的问题或渠道均已停用");
        }
        return run(enterprise,brand,actor,id,scheduled?"SCHEDULED":"MANUAL",questions,channels);
    }

    private long run(long enterprise,long brand,long actor,Long planId,String trigger,
                     List<Question> questions,List<Channel> channels) {
        if (channels.isEmpty()) throw KnowledgeService.conflict("暂无启用的采集渠道");
        if (questions.size()>100) throw KnowledgeService.conflict("模拟联调单次最多处理 100 道已启用问题");
        LocalDateTime time=now();
        var batchKey=new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_batch(enterprise_id,brand_id,trigger_type,batch_key,window_start,window_end,plan_id)
                VALUES (:enterprise,:brand,:trigger,:key,:start,:end,:plan)
                """).param("enterprise",enterprise).param("brand",brand).param("trigger",trigger)
                .param("key",UUID.randomUUID().toString()).param("start",time).param("end",time.plusSeconds(1))
                .param("plan",planId).update(batchKey,"id");
        long batch=batchKey.getKey().longValue();
        List<Summary> metrics=new ArrayList<>();
        for (Channel channel : channels) {
            Tally tally=new Tally();
            for (Question question : questions) {
                if (planId!=null && "REAL".equals(channel.layer()) && "GENERAL".equals(question.priority())
                        && sampledRecently(enterprise,brand,planId,question.id(),channel.id())) continue;
                sample(enterprise,brand,batch,time,channel,question,tally);
            }
            if (tally.samples>0) metrics.add(tally.summary(channel));
        }
        if (metrics.isEmpty()) throw KnowledgeService.conflict("这一轮没有到期的采集样本");
        var report=new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO baseline_report(enterprise_id,brand_id,window_start,window_end,rule_version,coverage_snapshot,
                    metrics_snapshot,status,created_by,batch_id)
                VALUES (?,?,?,?,?,?,?,'READY',?,?)
                """).params(enterprise,brand,time,time.plusSeconds(1),RULE,
                    write(Map.of("simulated",true,"channels",metrics.size())),write(metrics),actor,batch).update(report,"id");
        return report.getKey().longValue();
    }

    private void sample(long enterprise,long brand,long batch,LocalDateTime time,Channel channel,Question question,Tally tally) {
        List<Fact> standards=db.sql("""
                SELECT r.id,r.fact_content FROM question_fact f JOIN brand_knowledge k
                  ON k.id=f.knowledge_id AND k.brand_id=f.brand_id AND k.enterprise_id=f.enterprise_id
                JOIN knowledge_revision r ON r.knowledge_id=k.id AND r.status='APPROVED'
                WHERE f.enterprise_id=? AND f.brand_id=? AND f.question_id=?
                AND (r.effective_at IS NULL OR r.effective_at<=UTC_TIMESTAMP(6))
                AND r.revision_no=(SELECT MAX(x.revision_no) FROM knowledge_revision x
                    WHERE x.knowledge_id=k.id AND x.status='APPROVED'
                    AND (x.effective_at IS NULL OR x.effective_at<=UTC_TIMESTAMP(6)))
                AND (r.expires_at IS NULL OR r.expires_at>UTC_TIMESTAMP(6)) ORDER BY r.id
                """).params(enterprise,brand,question.id()).query(Fact.class).list();
        int seed=Math.floorMod(question.id()*17+channel.id()*3,10);
        boolean mentioned=seed<8;
        boolean recommended=seed<5;
        boolean cited=seed%3!=0;
        boolean valid=cited && seed<8;
        String answer="【模拟】"+channel.name()+"答复。"+(mentioned?"样本提及目标品牌。":"样本未提及目标品牌。")
                +(recommended?"样本推荐目标品牌。":"样本未推荐目标品牌。")
                +(standards.isEmpty()?"": "证据样例："+standards.get(0).factContent().substring(0,
                    Math.min(standards.get(0).factContent().length(),240)));
        var taskKey=new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_task(enterprise_id,brand_id,batch_id,question_id,channel_id,round_no,scheduled_at,
                    status,started_at,completed_at,outcome_code,query_params)
                VALUES (?,?,?,?,?,1,?,'SUCCEEDED',?,?,'SIMULATED',JSON_OBJECT('simulated',true))
                """).params(enterprise,brand,batch,question.id(),channel.id(),time,time,time).update(taskKey,"id");
        long task=taskKey.getKey().longValue();
        db.sql("""
                INSERT INTO monitor_attempt(task_id,attempt_no,status,started_at,finished_at,duration_ms)
                VALUES (?,1,'SUCCEEDED',?,?,0)
                """).params(task,time,time).update();
        var resultKey=new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO monitor_result(enterprise_id,brand_id,task_id,source_layer,capture_method,question_snapshot,
                    standard_answer_snapshot,fact_versions_snapshot,sampling_snapshot,answer_full_text,model_version,captured_at)
                VALUES (:enterprise,:brand,:task,:layer,'SIMULATED',:question,:standard,:facts,:config,:answer,:model,:time)
                """).param("enterprise",enterprise).param("brand",brand).param("task",task).param("layer",channel.layer())
                .param("question",question.questionText()).param("standard",question.standardAnswer()).param("facts",write(standards))
                .param("config",write(Map.of("simulated",true,"channelId",channel.id()))).param("answer",answer)
                .param("model",RULE).param("time",time).update(resultKey,"id");
        long result=resultKey.getKey().longValue();
        var assessmentKey=new GeneratedKeyHolder();
        db.sql("INSERT INTO result_assessment(result_id,rule_version,mentioned,recommended) VALUES (?,?,?,?)")
                .params(result,RULE,mentioned,recommended).update(assessmentKey,"id");
        for (Fact standard : standards) {
            db.sql("INSERT INTO fact_check(assessment_id,revision_id,verdict,evidence_excerpt) VALUES (?,?,?,?)")
                    .params(assessmentKey.getKey().longValue(),standard.id(),seed<8?"CORRECT":"INCORRECT","模拟核验").update();
        }
        if (cited) {
            db.sql("""
                    INSERT INTO monitor_citation(result_id,sequence_no,source_url,cited_snippet,verification_status)
                    VALUES (?,1,'https://example.invalid/simulated','模拟引用片段',?)
                    """).params(result,valid?"VALID":"INVALID").update();
        }
        tally.record(mentioned,recommended,standards.size(),seed<8,cited,valid,question.category());
    }

    private boolean sampledRecently(long enterprise,long brand,long plan,long question,long channel) {
        return db.sql("""
                SELECT EXISTS(SELECT 1 FROM monitor_task t JOIN monitor_batch b ON b.id=t.batch_id
                    AND b.enterprise_id=t.enterprise_id AND b.brand_id=t.brand_id
                WHERE t.enterprise_id=? AND t.brand_id=? AND b.plan_id=? AND t.question_id=? AND t.channel_id=?
                  AND t.status='SUCCEEDED' AND t.scheduled_at>UTC_TIMESTAMP(6)-INTERVAL 7 DAY)
                """).params(enterprise,brand,plan,question,channel).query(Boolean.class).single();
    }

    private List<Question> questions(long enterprise,long brand) {
        return db.sql("""
                SELECT id,category,priority,question_text,standard_answer FROM question
                WHERE enterprise_id=? AND brand_id=? AND status='ACTIVE' AND confirmed_at IS NOT NULL
                ORDER BY priority='CORE' DESC,id LIMIT 101
                """).params(enterprise,brand).query(Question.class).list();
    }

    private List<Channel> channels() {
        return db.sql("""
                SELECT c.id,p.name,c.source_layer AS layer FROM platform_channel c
                JOIN platform p ON p.id=c.platform_id WHERE c.enabled=TRUE AND p.enabled=TRUE ORDER BY c.id
                """).query(Channel.class).list();
    }

    private Report report(long enterprise,long brand,long id) {
        return db.sql("""
                SELECT r.id,r.batch_id,b.plan_id,r.status,r.rule_version,r.created_at,r.metrics_snapshot
                FROM baseline_report r JOIN monitor_batch b ON b.id=r.batch_id
                AND b.enterprise_id=r.enterprise_id AND b.brand_id=r.brand_id
                WHERE r.enterprise_id=? AND r.brand_id=? AND r.id=?
                """).params(enterprise,brand,id).query(Report.class).optional().orElseThrow(KnowledgeService::notFound);
    }

    private StoredPlan plan(long enterprise,long brand,long id) {
        return db.sql("""
                SELECT question_ids,channel_ids,interval_days,status,next_run_at FROM monitor_plan
                WHERE enterprise_id=? AND brand_id=? AND id=? FOR UPDATE
                """).params(enterprise,brand,id).query(StoredPlan.class).optional().orElseThrow(KnowledgeService::notFound);
    }

    private void ensureSimulation() {
        if (!simulationEnabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"当前未开启模拟采集");
        }
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private String write(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Unable to write monitoring snapshot",e); }
    }

    private List<Long> read(String value) {
        try { return json.readValue(value,IDS); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Invalid monitor plan",e); }
    }

    private static Double rate(int hits,int count) {
        return count==0 ? null : Math.round(hits*10000.0/count)/100.0;
    }

    private static String grade(int score) {
        if(score>=90) return "主导";
        if(score>=75) return "健康";
        if(score>=60) return "成长";
        if(score>=40) return "边缘";
        if(score>=20) return "危急";
        return "隐形";
    }

    private static final class Tally {
        int samples,mentions,recommendations,facts,correct,citations,valid;
        final java.util.Set<String> scenarios=new java.util.HashSet<>();
        void record(boolean mentioned,boolean recommended,int standards,boolean accurate,boolean cited,boolean useful,String category) {
            samples++;
            if (mentioned) mentions++;
            if (recommended) recommendations++;
            facts+=standards;
            if (accurate) correct+=standards;
            if (cited) citations++;
            if (useful) valid++;
            scenarios.add(category);
        }
        Summary summary(Channel channel) {
            Double mention=rate(mentions,samples);
            Double recommendation=rate(recommendations,samples);
            Double accuracy=rate(correct,facts);
            Double validity=rate(valid,citations);
            // Simulation uses equal subweights inside each diagnosed dimension. No score without both evidence denominators.
            Integer score=accuracy==null || validity==null ? null : (int)Math.round(
                    .2*(mention+(valid>0 ? 100 : 0))/2+.4*(recommendation+accuracy)/2
                    +.4*(validity+25*scenarios.size())/2);
            return new Summary(channel.name(),channel.layer(),samples,mention,recommendation,accuracy,validity,
                    score,score==null?null:grade(score));
        }
    }

    private record Question(long id,String category,String priority,String questionText,String standardAnswer) {}
    private record Channel(long id,String name,String layer) {}
    private record Fact(long id,String factContent) {}
    private record StoredPlan(String questionIds,String channelIds,int intervalDays,String status,LocalDateTime nextRunAt) {}
    public record PlanInput(String name,Long sourceReportId,int intervalDays) {}
    public record Plan(long id,String name,Long sourceReportId,int intervalDays,String status,LocalDateTime nextRunAt) {}
    public record DuePlan(long id,long enterpriseId,long brandId,long createdBy) {}
    public record Report(long id,long batchId,Long planId,String status,String ruleVersion,LocalDateTime createdAt,String metricsSnapshot) {}
    public record Result(long id,String platform,String sourceLayer,String questionSnapshot,String answerFullText,
                         LocalDateTime capturedAt,String sourceUrl,String citedSnippet) {}
    public record Trend(java.time.LocalDate day,String platform,String sourceLayer,int samples,int mentioned,int recommended) {}
    public record GapInput(long resultId,String gapType,String description,String evidenceExcerpt) {}
    public record Gap(long id,long resultId,String gapType,String description,String evidenceExcerpt) {}
    public record Summary(String platform,String layer,int samples,Double mentioned,Double recommended,Double accuracy,
                          Double citationValidity,Integer score,String grade) {}
}
