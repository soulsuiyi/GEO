package com.geomonitor.collection.device.controller;

import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.collection.device.dto.DeviceBatchResponse;
import com.geomonitor.collection.device.dto.DeviceBatchTaskResponse;
import com.geomonitor.collection.device.dto.DeviceCaptureResultResponse;
import com.geomonitor.collection.device.dto.DeviceCollectionBatchRequest;
import com.geomonitor.collection.device.service.DeviceCollectionService;
import com.geomonitor.common.dto.PageRequest;
import com.geomonitor.common.dto.PageResponse;
import com.geomonitor.security.service.AuthService;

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
    public List<DeviceBatchTaskResponse> batch(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                         @PathVariable long batchId) {
        return collection.batch(auth.current(jwt), brandId, batchId).stream().map(DeviceBatchTaskResponse::from).toList();
    }

    @GetMapping("/brands/{brandId}/device-collection-batches")
    public List<DeviceBatchResponse> batches(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId) {
        return collection.batches(auth.current(jwt), brandId).stream().map(DeviceBatchResponse::from).toList();
    }

    @GetMapping("/brands/{brandId}/device-collection-batches/page")
    public PageResponse<DeviceBatchResponse> batchPage(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        var request = new PageRequest(page, size);
        return PageResponse.from(collection.batchPage(auth.current(jwt), brandId, request),
                request, DeviceBatchResponse::from);
    }

    @GetMapping("/brands/{brandId}/device-collection-batches/{batchId}/results/{resultId}")
    public DeviceCaptureResultResponse result(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                      @PathVariable long batchId, @PathVariable long resultId) {
        var captured = collection.result(auth.current(jwt), brandId, batchId, resultId);
        return DeviceCaptureResultResponse.from(captured.answer(), captured.citations(), captured.screenshot());
    }

    @GetMapping(value = "/brands/{brandId}/device-collection-batches/{batchId}/results/{resultId}/screenshot",
            produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> screenshot(@AuthenticationPrincipal Jwt jwt, @PathVariable long brandId,
                                             @PathVariable long batchId, @PathVariable long resultId) {
        byte[] png = collection.screenshot(auth.current(jwt), brandId, batchId, resultId);
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore()).body(png);
    }

}
