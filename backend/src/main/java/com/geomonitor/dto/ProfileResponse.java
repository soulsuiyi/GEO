package com.geomonitor.dto;

import java.util.List;

public record ProfileResponse(long userId, Long enterpriseId, String role, List<MembershipResponse> memberships) {}
