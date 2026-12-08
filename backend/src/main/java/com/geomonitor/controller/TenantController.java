package com.geomonitor.controller;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.dto.AddMemberRequest;
import com.geomonitor.dto.BrandResponse;
import com.geomonitor.dto.CreateBrandRequest;
import com.geomonitor.dto.CreateEnterpriseRequest;
import com.geomonitor.dto.CreateMemberRequest;
import com.geomonitor.dto.EnterpriseResponse;
import com.geomonitor.dto.MemberResponse;
import com.geomonitor.dto.StatusRequest;
import com.geomonitor.dto.UpdateBrandRequest;
import com.geomonitor.dto.UpdateMemberRequest;
import com.geomonitor.service.AuthService;
import com.geomonitor.service.TenantService;

@RestController
@RequestMapping("/api/v1")
@Profile("mysql")
public class TenantController {
    private final AuthService auth;
    private final TenantService tenants;

    public TenantController(AuthService auth, TenantService tenants) {
        this.auth = auth;
        this.tenants = tenants;
    }

    @GetMapping("/platform/enterprises")
    public List<EnterpriseResponse> enterprises(@AuthenticationPrincipal Jwt jwt) {
        return tenants.enterprises(auth.current(jwt)).stream().map(EnterpriseResponse::from).toList();
    }

    @PostMapping("/platform/enterprises")
    @ResponseStatus(HttpStatus.CREATED)
    public EnterpriseResponse createEnterprise(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateEnterpriseRequest input) {
        return EnterpriseResponse.from(tenants.createEnterprise(auth.current(jwt), input));
    }

    @PatchMapping("/platform/enterprises/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void enterpriseStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody StatusRequest input) {
        tenants.enterpriseStatus(auth.current(jwt), id, input.status());
    }

    @GetMapping("/members")
    public List<MemberResponse> members(@AuthenticationPrincipal Jwt jwt) {
        return tenants.members(auth.current(jwt)).stream().map(MemberResponse::from).toList();
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse createMember(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateMemberRequest input) {
        return MemberResponse.from(tenants.createMember(auth.current(jwt), input));
    }

    @PostMapping("/platform/enterprises/{enterpriseId}/members/existing")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse addMember(@AuthenticationPrincipal Jwt jwt, @PathVariable long enterpriseId,
                            @RequestBody AddMemberRequest input) {
        return MemberResponse.from(tenants.addExistingMember(auth.current(jwt), enterpriseId, input));
    }

    @PatchMapping("/members/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeMember(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody UpdateMemberRequest input) {
        tenants.changeMember(auth.current(jwt), id, input);
    }

    @GetMapping("/brands")
    public List<BrandResponse> brands(@AuthenticationPrincipal Jwt jwt) {
        return tenants.brands(auth.current(jwt)).stream().map(BrandResponse::from).toList();
    }

    @GetMapping("/brands/{id}")
    public BrandResponse brand(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return BrandResponse.from(tenants.brand(auth.current(jwt), id));
    }

    @PostMapping("/brands")
    @ResponseStatus(HttpStatus.CREATED)
    public BrandResponse createBrand(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateBrandRequest input) {
        return BrandResponse.from(tenants.createBrand(auth.current(jwt), input));
    }

    @PatchMapping("/brands/{id}")
    public BrandResponse changeBrand(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody UpdateBrandRequest input) {
        return BrandResponse.from(tenants.changeBrand(auth.current(jwt), id, input));
    }
}
