package com.geomonitor.controller;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.common.enums.CollectionLoginStatus;
import com.geomonitor.dto.CollectionAccountDetailResponse;
import com.geomonitor.dto.CollectionAccountRequest;
import com.geomonitor.dto.CollectionAccountResponse;
import com.geomonitor.dto.CollectionAccountSummaryResponse;
import com.geomonitor.dto.CollectionChannelAvailabilityResponse;
import com.geomonitor.dto.CollectionChannelResponse;
import com.geomonitor.dto.CollectionDeviceRequest;
import com.geomonitor.dto.CollectionDeviceResponse;
import com.geomonitor.dto.CollectionSessionRequest;
import com.geomonitor.service.AuthService;
import com.geomonitor.service.CollectionAccountService;

@RestController
@RequestMapping("/api/v1")
@Profile("mysql")
public class CollectionAccountController {
    private final AuthService auth;
    private final CollectionAccountService accounts;

    public CollectionAccountController(AuthService auth, CollectionAccountService accounts) {
        this.auth = auth;
        this.accounts = accounts;
    }

    @GetMapping("/collection-accounts")
    public List<CollectionAccountSummaryResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return accounts.accounts(auth.current(jwt)).stream()
                .map(summary -> CollectionAccountSummaryResponse.from(summary.account(), summary.brandIds(),
                        summary.confirmedChannelIds())).toList();
    }

    @GetMapping("/collection-accounts/{id}")
    public CollectionAccountDetailResponse detail(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        var detail = accounts.detail(auth.current(jwt), id);
        return CollectionAccountDetailResponse.from(detail.account(), detail.brandIds(), detail.sessions(), detail.attempts());
    }

    @PostMapping("/collection-accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public CollectionAccountResponse create(@AuthenticationPrincipal Jwt jwt, @RequestBody CollectionAccountRequest input) {
        return CollectionAccountResponse.from(accounts.create(auth.current(jwt), input));
    }

    @PatchMapping("/collection-accounts/{id}")
    public CollectionAccountResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                                    @RequestBody CollectionAccountRequest input) {
        return CollectionAccountResponse.from(accounts.update(auth.current(jwt), id, input));
    }

    @GetMapping("/collection-channels")
    public List<CollectionChannelResponse> channels(@AuthenticationPrincipal Jwt jwt) {
        return accounts.channels(auth.current(jwt)).stream().map(CollectionChannelResponse::from).toList();
    }

    @GetMapping("/collection-devices")
    public List<CollectionDeviceResponse> devices(@AuthenticationPrincipal Jwt jwt) {
        return accounts.devices(auth.current(jwt)).stream().map(CollectionDeviceResponse::from).toList();
    }

    @PostMapping("/collection-devices")
    @ResponseStatus(HttpStatus.CREATED)
    public long registerDevice(@AuthenticationPrincipal Jwt jwt, @RequestBody CollectionDeviceRequest input) {
        return accounts.registerDevice(auth.current(jwt), input);
    }

    @PutMapping("/collection-accounts/{id}/brands/{brandId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void grant(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long brandId) {
        accounts.changeGrant(auth.current(jwt), id, brandId, true);
    }

    @DeleteMapping("/collection-accounts/{id}/brands/{brandId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long brandId) {
        accounts.changeGrant(auth.current(jwt), id, brandId, false);
    }

    @PostMapping("/collection-accounts/{id}/sessions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void bind(@AuthenticationPrincipal Jwt jwt, @PathVariable long id,
                     @RequestBody CollectionSessionRequest input) {
        accounts.bind(auth.current(jwt), id, input);
    }

    @PutMapping("/collection-accounts/{id}/sessions/{sessionId}/manual-confirmation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmLogin(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long sessionId) {
        accounts.recordLogin(auth.current(jwt), id, sessionId, CollectionLoginStatus.MANUAL_CONFIRMED);
    }

    @PutMapping("/collection-accounts/{id}/sessions/{sessionId}/reauthorization")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void requireLogin(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long sessionId) {
        accounts.recordLogin(auth.current(jwt), id, sessionId, CollectionLoginStatus.REAUTH_REQUIRED);
    }

    @DeleteMapping("/collection-accounts/{id}/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unbind(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @PathVariable long sessionId) {
        accounts.unbind(auth.current(jwt), id, sessionId);
    }

    @GetMapping("/brands/{brandId}/collection-channel-availability")
    public List<CollectionChannelAvailabilityResponse> availability(@AuthenticationPrincipal Jwt jwt,
                                                                    @PathVariable long brandId) {
        return accounts.availability(auth.current(jwt), brandId).stream()
                .map(CollectionChannelAvailabilityResponse::from).toList();
    }
}
