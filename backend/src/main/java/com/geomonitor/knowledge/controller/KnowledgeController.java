package com.geomonitor.knowledge.controller;

import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.dto.PageResponse;
import com.geomonitor.knowledge.dto.FactRequest;
import com.geomonitor.knowledge.dto.KnowledgeFactResponse;
import com.geomonitor.knowledge.dto.KnowledgeReviewResponse;
import com.geomonitor.knowledge.dto.KnowledgeRevisionResponse;
import com.geomonitor.knowledge.dto.ReviewFactRequest;
import com.geomonitor.knowledge.service.KnowledgeService;
import com.geomonitor.security.service.AuthService;

@RestController
@RequestMapping("/api/v1/brands/{brandId}/knowledge")
@Profile("mysql")
public class KnowledgeController {
    private final AuthService auth;
    private final KnowledgeService knowledge;

    public KnowledgeController(AuthService auth, KnowledgeService knowledge) {
        this.auth = auth;
        this.knowledge = knowledge;
    }

    @GetMapping
    public List<KnowledgeFactResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId) {
        return knowledge.list(auth.current(jwt),brandId).stream().map(KnowledgeFactResponse::from).toList();
    }

    @GetMapping("/page")
    public PageResponse<KnowledgeFactResponse> page(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
            @RequestParam(defaultValue = "false") boolean overview,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        var request = new PageRequest(page, size);
        return PageResponse.from(knowledge.page(auth.current(jwt), brandId, overview, request),
                request, KnowledgeFactResponse::from);
    }

    @GetMapping("/overview")
    public List<KnowledgeFactResponse> overview(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId) {
        return knowledge.overview(auth.current(jwt),brandId).stream().map(KnowledgeFactResponse::from).toList();
    }

    @GetMapping("/{id}/revisions")
    public List<KnowledgeRevisionResponse> revisions(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id) {
        return knowledge.revisions(auth.current(jwt),brandId,id).stream().map(KnowledgeRevisionResponse::from).toList();
    }

    @GetMapping("/{id}/reviews")
    public List<KnowledgeReviewResponse> reviews(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id) {
        return knowledge.reviews(auth.current(jwt),brandId,id).stream().map(KnowledgeReviewResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Long> create(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,@RequestBody FactRequest input) {
        return Map.of("id",knowledge.create(auth.current(jwt),brandId,input));
    }

    @PostMapping("/{id}/revisions")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Long> revise(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,@PathVariable long id,
                                  @RequestBody FactRequest input) {
        return Map.of("revisionId",knowledge.revise(auth.current(jwt),brandId,id,input));
    }

    @PostMapping("/{id}/revisions/{revisionId}/submit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void submit(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,@PathVariable long id,
                       @PathVariable long revisionId,@RequestBody(required=false) FactRequest input) {
        knowledge.submit(auth.current(jwt),brandId,id,revisionId,input);
    }

    @PostMapping("/{id}/revisions/{revisionId}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void review(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,@PathVariable long id,
                       @PathVariable long revisionId,@RequestBody ReviewFactRequest input) {
        knowledge.review(auth.current(jwt),brandId,id,revisionId,input);
    }
}
