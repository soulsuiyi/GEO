package com.geomonitor.security.dto;

import java.util.List;

import com.geomonitor.tenant.dto.MembershipResponse;

public record ProfileResponse(long userId, Long enterpriseId, String role, List<MembershipResponse> memberships) {}
