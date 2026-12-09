package com.geomonitor.controller;

import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.dto.DeviceCollectionBatchRequest;
import com.geomonitor.dto.DeviceCollectionLeaseResponse;
import com.geomonitor.dto.DeviceCollectionResultRequest;
import com.geomonitor.repository.projection.DeviceBatchTaskRow;
import com.geomonitor.service.AuthService;
import com.geomonitor.service.DeviceCollectionService;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1")
public class DeviceCollectionController {
    private final AuthService auth;
    private final DeviceCollectionService collection;

    public DeviceCollectionController(AuthService auth, DeviceCollectionService collection) {
        this.auth = auth;
        this.collection = collection;
    }

    @PostMapping("/brands/{brandId}/device-collection-batches")
    public ResponseEntity<Map<String, Long>> enqueue(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                                     @RequestBody DeviceCollectionBatchRequest input) {
        return ResponseEntity.accepted().body(Map.of("batchId", collection.createBatch(auth.current(jwt), brandId, input)));
    }

    @GetMapping("/brands/{brandId}/device-collection-batches/{batchId}")
    public List<DeviceBatchTaskRow> batch(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                         @PathVariable long batchId) {
        return collection.batch(auth.current(jwt), brandId, batchId);
    }

    @GetMapping("/brands/{brandId}/device-collection-batches/{batchId}/results/{resultId}")
    public Map<String, String> answer(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                      @PathVariable long batchId, @PathVariable long resultId) {
        return Map.of("answer", collection.answer(auth.current(jwt), brandId, batchId, resultId));
    }

    @PostMapping("/collection-devices/{deviceId}/tasks/claim")
    public ResponseEntity<DeviceCollectionLeaseResponse> claim(@AuthenticationPrincipal Jwt jwt,
                                                               @PathVariable long deviceId) {
        return collection.claim(auth.current(jwt), deviceId).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/collection-devices/{deviceId}/tasks/{taskId}/result")
    public ResponseEntity<Map<String, Long>> complete(@AuthenticationPrincipal Jwt jwt, @PathVariable long deviceId,
                                                      @PathVariable long taskId,
                                                      @RequestBody DeviceCollectionResultRequest input) {
        Long result = collection.complete(auth.current(jwt), deviceId, taskId, input);
        return result == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(Map.of("resultId", result));
    }
}
