package com.geomonitor.controller;

import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.geomonitor.dto.ChannelConfigRequest;
import com.geomonitor.dto.CollectionAdapterOption;
import com.geomonitor.dto.PlatformConfigRequest;
import com.geomonitor.dto.PlatformConfigResponse;
import com.geomonitor.service.AuthService;
import com.geomonitor.service.PlatformConfigService;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/platform/collection")
public class PlatformConfigController {
    private final AuthService auth;
    private final PlatformConfigService configurations;

    public PlatformConfigController(AuthService auth, PlatformConfigService configurations) {
        this.auth = auth;
        this.configurations = configurations;
    }

    @GetMapping("/platforms")
    public List<PlatformConfigResponse> platforms(@AuthenticationPrincipal Jwt jwt) {
        return configurations.list(auth.current(jwt));
    }

    @GetMapping("/adapters")
    public List<CollectionAdapterOption> adapters(@AuthenticationPrincipal Jwt jwt) {
        return configurations.adapters(auth.current(jwt));
    }

    @PostMapping("/platforms")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> createPlatform(@AuthenticationPrincipal Jwt jwt, @RequestBody PlatformConfigRequest input) {
        return Map.of("id", configurations.savePlatform(auth.current(jwt), null, input));
    }

    @PutMapping("/platforms/{platform}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updatePlatform(@AuthenticationPrincipal Jwt jwt, @PathVariable long platform,
                               @RequestBody PlatformConfigRequest input) {
        configurations.savePlatform(auth.current(jwt), platform, input);
    }

    @PostMapping("/platforms/{platform}/channels")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> createChannel(@AuthenticationPrincipal Jwt jwt, @PathVariable long platform,
                                            @RequestBody ChannelConfigRequest input) {
        return Map.of("id", configurations.saveChannel(auth.current(jwt), platform, null, input));
    }

    @PutMapping("/platforms/{platform}/channels/{channel}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateChannel(@AuthenticationPrincipal Jwt jwt, @PathVariable long platform, @PathVariable long channel,
                              @RequestBody ChannelConfigRequest input) {
        configurations.saveChannel(auth.current(jwt), platform, channel, input);
    }
}
