package com.geomonitor.report.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.report.dto.AnalysisResponse;
import com.geomonitor.report.dto.ReviewRequest;
import com.geomonitor.report.service.ReviewService;
import com.geomonitor.security.service.AuthService;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/brands/{brandId}/monitoring/reports/{reportId}")
public class ReviewController {
    private final AuthService auth;
    private final ReviewService reviews;

    public ReviewController(AuthService auth, ReviewService reviews) {
        this.auth = auth;
        this.reviews = reviews;
    }

    @GetMapping("/analysis")
    public AnalysisResponse analyze(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long reportId) {
        return reviews.analyze(auth.current(jwt),brandId,reportId);
    }

    @PostMapping("/results/{resultId}/suggestion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suggest(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long reportId,
                        @PathVariable long resultId) {
        reviews.suggest(auth.current(jwt),brandId,reportId,resultId);
    }

    @PutMapping("/results/{resultId}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long reportId,
                     @PathVariable long resultId, @RequestBody ReviewRequest input) {
        reviews.save(auth.current(jwt),brandId,reportId,resultId,input);
    }
}
