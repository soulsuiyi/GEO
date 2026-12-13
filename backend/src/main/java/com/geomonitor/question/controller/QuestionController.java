package com.geomonitor.question.controller;

import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.dto.PageResponse;
import com.geomonitor.question.dto.QuestionRequest;
import com.geomonitor.question.dto.QuestionResponse;
import com.geomonitor.question.service.QuestionService;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.tenant.dto.StatusRequest;

@RestController
@RequestMapping("/api/v1/brands/{brandId}/questions")
@Profile("mysql")
public class QuestionController {
    private final AuthService auth;
    private final QuestionService questions;

    public QuestionController(AuthService auth,QuestionService questions) {
        this.auth=auth;
        this.questions=questions;
    }

    @GetMapping
    public List<QuestionResponse> list(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId) {
        return questions.list(auth.current(jwt),brandId).stream().map(QuestionResponse::from).toList();
    }

    @GetMapping("/page")
    public PageResponse<QuestionResponse> page(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "") String userPerspective, @RequestParam(defaultValue = "") String intentType,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        var request = new PageRequest(page, size);
        return PageResponse.from(questions.page(auth.current(jwt), brandId, category, userPerspective, intentType, request),
                request, QuestionResponse::from);
    }

    @GetMapping("/{id}/facts")
    public List<Long> facts(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,@PathVariable long id) {
        return questions.facts(auth.current(jwt),brandId,id);
    }

    @PostMapping("/candidates")
    public List<QuestionRequest> candidates(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId) {
        return questions.candidates(auth.current(jwt),brandId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Long> create(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,@RequestBody QuestionRequest input) {
        return Map.of("id",questions.create(auth.current(jwt),brandId,input));
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,@PathVariable long id,@RequestBody QuestionRequest input) {
        questions.update(auth.current(jwt),brandId,id,input);
    }

    @PatchMapping("/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void status(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,@PathVariable long id,@RequestBody StatusRequest input) {
        questions.changeStatus(auth.current(jwt),brandId,id,input.status());
    }
}
