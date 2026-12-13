package com.geomonitor.collection.manual.controller;

import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.collection.manual.dto.ManualCaptureDecisionRequest;
import com.geomonitor.collection.manual.dto.ManualCaptureDetailResponse;
import com.geomonitor.collection.manual.dto.ManualCaptureRequest;
import com.geomonitor.collection.manual.dto.ManualCaptureResponse;
import com.geomonitor.collection.manual.service.ManualCaptureService;
import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.dto.PageResponse;
import com.geomonitor.common.enums.ManualCaptureStatus;
import com.geomonitor.security.service.AuthService;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/brands/{brandId}/manual-captures")
public class ManualCaptureController {
    private final AuthService auth;
    private final ManualCaptureService captures;

    public ManualCaptureController(AuthService auth, ManualCaptureService captures) {
        this.auth = auth;
        this.captures = captures;
    }

    @GetMapping
    public List<ManualCaptureResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                           @RequestParam(required = false) ManualCaptureStatus status) {
        return captures.list(auth.current(jwt), brandId, status).stream().map(ManualCaptureResponse::from).toList();
    }

    @GetMapping("/page")
    public PageResponse<ManualCaptureResponse> page(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
            @RequestParam(required = false) ManualCaptureStatus status,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        var request = new PageRequest(page, size);
        return PageResponse.from(captures.page(auth.current(jwt), brandId, status, request),
                request, ManualCaptureResponse::from);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> submit(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                    @RequestBody ManualCaptureRequest input) {
        return Map.of("id", captures.submit(auth.current(jwt), brandId, input));
    }

    @GetMapping("/{id}")
    public ManualCaptureDetailResponse detail(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                              @PathVariable long id) {
        var detail = captures.detail(auth.current(jwt), brandId, id);
        return new ManualCaptureDetailResponse(detail.answer(), detail.citations(), detail.screenshot());
    }

    @GetMapping(value = "/{id}/screenshot", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> screenshot(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                             @PathVariable long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(captures.screenshot(auth.current(jwt), brandId, id));
    }

    @PutMapping("/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void review(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId, @PathVariable long id,
                       @RequestBody ManualCaptureDecisionRequest input) {
        captures.review(auth.current(jwt), brandId, id, input);
    }
}
