package com.geomonitor.monitoring.controller;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.monitoring.dto.ApiBatchResponse;
import com.geomonitor.monitoring.service.ApiBatchService;
import com.geomonitor.security.service.AuthService;

/** 诊断和持续监测共享的 API 批次进度与控制入口。 */
@RestController
@Profile("mysql")
@RequestMapping("/api/v1/brands/{brandId}/monitoring/api-batches")
public class ApiBatchController {
    private final AuthService auth;
    private final ApiBatchService batches;

    public ApiBatchController(AuthService auth, ApiBatchService batches) {
        this.auth = auth;
        this.batches = batches;
    }

    @GetMapping
    public List<ApiBatchResponse> progress(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
            @RequestParam(defaultValue = "false") boolean monitoring, @RequestParam(required = false) Long batchId) {
        return batches.progress(auth.current(jwt), brandId, monitoring, batchId).stream().map(ApiBatchResponse::from).toList();
    }

    @PostMapping("/{batchId}/{action}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                       @PathVariable long batchId, @PathVariable String action) {
        batches.change(auth.current(jwt), brandId, batchId, action);
    }
}
