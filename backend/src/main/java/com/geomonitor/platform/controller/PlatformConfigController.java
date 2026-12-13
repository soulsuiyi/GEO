package com.geomonitor.platform.controller;

import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.platform.dto.ChannelApiKeyRequest;
import com.geomonitor.platform.dto.ChannelConfigRequest;
import com.geomonitor.platform.dto.CollectionAdapterOption;
import com.geomonitor.platform.dto.PlatformConfigRequest;
import com.geomonitor.platform.dto.PlatformConfigResponse;
import com.geomonitor.platform.service.ChannelApiKeyService;
import com.geomonitor.platform.service.PlatformConfigService;
import com.geomonitor.security.service.AuthService;

@RestController
@Profile("mysql")
@RequestMapping("/api/v1/platform/collection")
public class PlatformConfigController {
    private final AuthService auth;
    private final PlatformConfigService configurations;
    private final ChannelApiKeyService apiKeys;

    public PlatformConfigController(AuthService auth, PlatformConfigService configurations, ChannelApiKeyService apiKeys) {
        this.auth = auth;
        this.configurations = configurations;
        this.apiKeys = apiKeys;
    }

    @GetMapping("/platforms/{platform}/channels/{channel}/api-key")
    public Map<String, String> apiKeyStatus(@AuthenticationPrincipal Jwt jwt,
            @PathVariable long platform, @PathVariable long channel) {
        return Map.of("status",apiKeys.status(auth.current(jwt),platform,channel));
    }

    @PutMapping("/platforms/{platform}/channels/{channel}/api-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveApiKey(@AuthenticationPrincipal Jwt jwt, @PathVariable long platform, @PathVariable long channel,
                           @RequestBody ChannelApiKeyRequest input) {
        apiKeys.change(auth.current(jwt),platform,channel,input.key() == null ? "" : input.key());
    }

    @DeleteMapping("/platforms/{platform}/channels/{channel}/api-key")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearApiKey(@AuthenticationPrincipal Jwt jwt, @PathVariable long platform, @PathVariable long channel) {
        apiKeys.change(auth.current(jwt),platform,channel,null);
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
