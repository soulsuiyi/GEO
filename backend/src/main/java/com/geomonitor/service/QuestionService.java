package com.geomonitor.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geomonitor.dto.QuestionRequest;
import com.geomonitor.entity.Question;
import com.geomonitor.repository.QuestionRepository;
import com.geomonitor.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class QuestionService {
    private static final Set<String> CATEGORY = Set.of("BRAND","PRODUCT","PURCHASE","CORRECTION");
    private static final Set<String> PERSPECTIVE = Set.of("DECIDER","USER","COMPARER");
    private static final Set<String> INTENT = Set.of("LEARN","COMPARE","VERIFY","AVOID","BUY");
    private static final Set<String> PRIORITY = Set.of("CORE","GENERAL");
    private static final Set<String> SOURCES = Set.of("MANUAL","IMPORT","AI");
    private final QuestionRepository repository;
    private final BrandAccessService brandAccess;
    private final boolean simulationEnabled;

    public QuestionService(QuestionRepository repository, BrandAccessService brandAccess,
                           @Value("${GEO_SIMULATION_ENABLED:false}") boolean simulationEnabled) {
        this.repository = repository;
        this.brandAccess = brandAccess;
        this.simulationEnabled=simulationEnabled;
    }

    public List<Question> list(Viewer actor, long brandId) {
        brandAccess.requireBrand(actor,brandId);
        return repository.list(actor.enterpriseId(), brandId);
    }

    public List<Long> facts(Viewer actor,long brandId,long id) {
        brandAccess.requireBrand(actor,brandId);
        requireQuestion(actor,brandId,id);
        return repository.factIds(actor.enterpriseId(), brandId, id);
    }

    public List<QuestionRequest> candidates(Viewer actor,long brandId) {
        brandAccess.requireEditor(actor);
        brandAccess.requireBrand(actor,brandId);
        if (!simulationEnabled) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"当前未开启模拟出题");
        }
        String brand = brandAccess.brandName(actor, brandId);
        return List.of(
                new QuestionRequest("BRAND","DECIDER","LEARN",brand+"主要提供哪些产品或服务？",null,"CORE","AI",List.of()),
                new QuestionRequest("PRODUCT","USER","VERIFY","如何核验"+brand+"的服务能力和适用场景？",null,"GENERAL","AI",List.of()),
                new QuestionRequest("PURCHASE","COMPARER","COMPARE","选择"+brand+"时可以比较哪些条件？",null,"GENERAL","AI",List.of()));
    }

    @Transactional
    public long create(Viewer actor,long brandId,QuestionRequest input) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor,brandId);
        String source=oneOf(input.sourceType(),SOURCES,"无效的问题来源");

        input = validateQuestion(input);
        long id = repository.insert(actor.enterpriseId(), brandId, actor.userId(), source, input.category(), input.userPerspective(), input.intentType(), input.questionText(), input.standardAnswer(), input.priority());
        replaceFacts(actor,brandId,id,input.factIds());
        audit(actor,brandId,id,"CREATE");
        return id;
    }

    @Transactional
    public void update(Viewer actor,long brandId,long id,QuestionRequest input) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor,brandId);
        requireQuestion(actor,brandId,id);
        input = validateQuestion(input);
        repository.update(actor.enterpriseId(), brandId, id, input.category(), input.userPerspective(), input.intentType(), input.questionText(), input.standardAnswer(), input.priority());
        replaceFacts(actor,brandId,id,input.factIds());
        audit(actor,brandId,id,"UPDATE");
    }

    @Transactional
    public void changeStatus(Viewer actor,long brandId,long id,String status) {
        brandAccess.requireEditor(actor);
        brandAccess.lockWritableBrand(actor,brandId);
        requireQuestion(actor,brandId,id);
        oneOf(status,Set.of("ACTIVE","DISABLED"),"无效的问题状态");
        if ("ACTIVE".equals(status)) {
            repository.enable(actor.enterpriseId(), brandId, id, actor.userId());
        } else {
            repository.disable(actor.enterpriseId(), brandId, id);
        }
        audit(actor,brandId,id,status);
    }

    private void requireQuestion(Viewer actor,long brandId,long id) {
        repository.findId(actor.enterpriseId(), brandId, id).orElseThrow(KnowledgeService::notFound);
    }

    private void replaceFacts(Viewer actor,long brandId,long id,List<Long> ids) {
        List<Long> facts = ids==null ? List.of() : ids;
        if (facts.size()>100 || facts.stream().anyMatch(f -> f==null || f<=0)
                || new HashSet<>(facts).size()!=facts.size()) {
            throw KnowledgeService.badRequest("事实关联无效");
        }
        if (!facts.isEmpty()) {
            long match=repository.countFacts(actor.enterpriseId(), brandId, facts);
            if (match!=facts.size()) {
                throw KnowledgeService.badRequest("仅可关联当前品牌的事实");
            }
        }
        repository.deleteFactLinks(actor.enterpriseId(), brandId, id);
        for (long fact : facts) {
            repository.insertFactLink(actor.enterpriseId(), brandId, id, fact);
        }
    }

    private QuestionRequest validateQuestion(QuestionRequest input) {
        String answer=input.standardAnswer()==null || input.standardAnswer().isBlank() ? null
                : AuthService.required(input.standardAnswer(),12000,"标准答案最多 12000 个字符");
        return new QuestionRequest(
                oneOf(input.category(), CATEGORY, "无效的问题分类"),
                oneOf(input.userPerspective(), PERSPECTIVE, "无效的用户视角"),
                oneOf(input.intentType(), INTENT, "无效的意图"),
                AuthService.required(input.questionText(), 4000, "请输入问题，最多 4000 个字符"),
                answer, oneOf(input.priority(), PRIORITY, "无效的优先级"), input.sourceType(), input.factIds());
    }

    private static String oneOf(String value,Set<String> values,String error) {
        if(value==null || !values.contains(value)){throw KnowledgeService.badRequest(error);}
        return value;
    }

    private void audit(Viewer actor,long brandId,long id,String action) {
        repository.audit(actor.enterpriseId(), brandId, actor.userId(), action, id, UUID.randomUUID().toString());
    }
}
