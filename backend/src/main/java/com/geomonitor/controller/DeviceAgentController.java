package com.geomonitor.controller;

import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.dto.DeviceAgentCredentialResponse;
import com.geomonitor.dto.DeviceCollectionLeaseResponse;
import com.geomonitor.dto.DeviceCollectionResultRequest;
import com.geomonitor.dto.DeviceLoginProbeResponse;
import com.geomonitor.dto.DeviceLoginProbeResultRequest;
import com.geomonitor.service.AuthService;
import com.geomonitor.service.DeviceAgentService;
import com.geomonitor.service.DeviceCollectionService;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1")
public class DeviceAgentController {
    private static final String DEVICE_CREDENTIAL = "X-GEO-Device-Token";

    private final AuthService auth;
    private final DeviceAgentService devices;
    private final DeviceCollectionService collection;

    public DeviceAgentController(AuthService auth, DeviceAgentService devices, DeviceCollectionService collection) {
        this.auth = auth;
        this.devices = devices;
        this.collection = collection;
    }

    /** 参数解析异常可能带入原始请求值，设备接口统一返回简短错误。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> invalidPayload() {
        return ResponseEntity.badRequest().body(Map.of("message", "设备请求格式无效"));
    }

    @PostMapping("/collection-devices/{deviceId}/agent-credential")
    public ResponseEntity<DeviceAgentCredentialResponse> issue(@AuthenticationPrincipal Jwt jwt,
                                                               @PathVariable long deviceId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(devices.issue(auth.current(jwt), deviceId));
    }

    @DeleteMapping("/collection-devices/{deviceId}/agent-credential")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable long deviceId) {
        devices.revoke(auth.current(jwt), deviceId);
    }

    @PostMapping("/collection-accounts/{accountId}/sessions/{sessionId}/login-probe")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestProbe(@AuthenticationPrincipal Jwt jwt, @PathVariable long accountId,
                             @PathVariable long sessionId) {
        devices.requestProbe(auth.current(jwt), accountId, sessionId);
    }

    @PostMapping("/device-agent/{deviceId}/login-probes/claim")
    public ResponseEntity<DeviceLoginProbeResponse> claimLoginProbe(@PathVariable long deviceId,
            @RequestHeader(value = DEVICE_CREDENTIAL, required = false) String credential,
            @RequestParam(required = false) String platformCode, @RequestParam(required = false) String channelCode,
            @RequestParam(required = false) String sessionRef, @RequestParam(required = false) String adapterCode) {
        return devices.claimProbe(deviceId, credential, platformCode, channelCode, sessionRef, adapterCode)
                .map(probe -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(probe))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/device-agent/{deviceId}/login-probes/{sessionId}/result")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void loginResult(@PathVariable long deviceId, @PathVariable long sessionId,
            @RequestHeader(value = DEVICE_CREDENTIAL, required = false) String credential,
            @RequestBody DeviceLoginProbeResultRequest input) {
        devices.recordProbe(deviceId, credential, sessionId, input);
    }

    @PostMapping("/device-agent/{deviceId}/tasks/claim")
    public ResponseEntity<DeviceCollectionLeaseResponse> claimTask(@PathVariable long deviceId,
            @RequestHeader(value = DEVICE_CREDENTIAL, required = false) String credential,
            @RequestParam(required = false) String platformCode, @RequestParam(required = false) String channelCode,
            @RequestParam(required = false) String sessionRef, @RequestParam(required = false) String adapterCode) {
        return collection.claim(deviceId, credential, platformCode, channelCode, sessionRef, adapterCode)
                .map(task -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(task))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/device-agent/{deviceId}/tasks/{taskId}/result")
    public ResponseEntity<Map<String, Long>> complete(@PathVariable long deviceId, @PathVariable long taskId,
            @RequestHeader(value = DEVICE_CREDENTIAL, required = false) String credential,
            @RequestBody DeviceCollectionResultRequest input) {
        Long result = collection.complete(deviceId, credential, taskId, input);
        return result == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(Map.of("resultId", result));
    }
}
