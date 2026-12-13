package com.geomonitor.tenant.dto;

import com.geomonitor.tenant.repository.projection.EnterpriseMemberRow;

public record MemberResponse(long id, String loginName, String role, String status) {
    public static MemberResponse from(EnterpriseMemberRow row) {
        return new MemberResponse(row.id(), row.loginName(), row.role(), row.status());
    }
}
