package com.geomonitor.report.controller;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.report.dto.AutoReviewResponse;
import com.geomonitor.report.service.AutoReviewService;
import com.geomonitor.security.service.AuthService;

@RestController
@RequestMapping("/api/v1/brands/{brandId}/monitoring")
@Profile("mysql")
public class AutoReviewController {
    private final AuthService auth;
    private final AutoReviewService reviews;

    public AutoReviewController(AuthService auth,AutoReviewService reviews) {
        this.auth = auth;
        this.reviews = reviews;
    }

    @GetMapping("/auto-review")
    public AutoReviewResponse status(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId) {
        return reviews.status(auth.current(jwt),brandId);
    }

    @PutMapping("/auto-review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void configure(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,
                          @RequestBody AutoReviewResponse.Setting input) {
        reviews.configure(auth.current(jwt),brandId,input.enabled());
    }

    @GetMapping("/reports/{reportId}/auto-reviews")
    public List<AutoReviewResponse.Task> list(@AuthenticationPrincipal Jwt jwt,@PathVariable long brandId,
                                             @PathVariable long reportId) {
        return reviews.list(auth.current(jwt),brandId,reportId);
    }
}
