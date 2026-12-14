package com.geomonitor.platform.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.collection.api.ReviewModelClient;
import com.geomonitor.platform.dto.ReviewModelRequest;
import com.geomonitor.platform.dto.ReviewModelResponse;
import com.geomonitor.platform.service.ReviewModelService;
import com.geomonitor.security.service.AuthService;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/platform/collection/review-model")
public class ReviewModelController {
    private final AuthService auth;
    private final ReviewModelService service;
    private final ReviewModelClient client;

    public ReviewModelController(AuthService auth, ReviewModelService service, ReviewModelClient client) {
        this.auth = auth;
        this.service = service;
        this.client = client;
    }

    @GetMapping
    public ReviewModelResponse status(@AuthenticationPrincipal Jwt jwt) {
        return service.status(auth.current(jwt),client.environmentEnabled());
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@AuthenticationPrincipal Jwt jwt,@RequestBody ReviewModelRequest input) {
        service.save(auth.current(jwt),input);
    }

    @PostMapping("/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@AuthenticationPrincipal Jwt jwt) {
        service.disable(auth.current(jwt));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@AuthenticationPrincipal Jwt jwt) {
        service.reset(auth.current(jwt));
    }
}
