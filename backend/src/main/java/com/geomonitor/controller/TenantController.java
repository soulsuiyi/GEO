package com.geomonitor.controller;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import com.geomonitor.service.AuthService;
import com.geomonitor.service.TenantService;
import com.geomonitor.service.TenantService.*;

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
    public List<NamedResource> enterprises(@AuthenticationPrincipal Jwt jwt) {
        return tenants.enterprises(auth.current(jwt));
    }

    @PostMapping("/platform/enterprises")
    @ResponseStatus(HttpStatus.CREATED)
    public NamedResource createEnterprise(@AuthenticationPrincipal Jwt jwt, @RequestBody EnterpriseInput input) {
        return tenants.createEnterprise(auth.current(jwt), input);
    }

    @PatchMapping("/platform/enterprises/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void enterpriseStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody Status input) {
        tenants.enterpriseStatus(auth.current(jwt), id, input.status());
    }

    @GetMapping("/members")
    public List<Member> members(@AuthenticationPrincipal Jwt jwt) {
        return tenants.members(auth.current(jwt));
    }

    @PostMapping("/members")
    @ResponseStatus(HttpStatus.CREATED)
    public Member createMember(@AuthenticationPrincipal Jwt jwt, @RequestBody MemberInput input) {
        return tenants.createMember(auth.current(jwt), input);
    }

    @PostMapping("/platform/enterprises/{enterpriseId}/members/existing")
    @ResponseStatus(HttpStatus.CREATED)
    public Member addMember(@AuthenticationPrincipal Jwt jwt, @PathVariable long enterpriseId,
                            @RequestBody ExistingMemberInput input) {
        return tenants.addExistingMember(auth.current(jwt), enterpriseId, input);
    }

    @PatchMapping("/members/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeMember(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody MemberChange input) {
        tenants.changeMember(auth.current(jwt), id, input);
    }

    @GetMapping("/brands")
    public List<Brand> brands(@AuthenticationPrincipal Jwt jwt) {
        return tenants.brands(auth.current(jwt));
    }

    @GetMapping("/brands/{id}")
    public Brand brand(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        return tenants.brand(auth.current(jwt), id);
    }

    @PostMapping("/brands")
    @ResponseStatus(HttpStatus.CREATED)
    public Brand createBrand(@AuthenticationPrincipal Jwt jwt, @RequestBody BrandInput input) {
        return tenants.createBrand(auth.current(jwt), input);
    }

    @PatchMapping("/brands/{id}")
    public Brand changeBrand(@AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody BrandChange input) {
        return tenants.changeBrand(auth.current(jwt), id, input);
    }

    public record Status(String status) {}
}
