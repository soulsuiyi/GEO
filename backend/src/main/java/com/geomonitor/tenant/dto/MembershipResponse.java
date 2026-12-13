package com.geomonitor.tenant.dto;

import com.geomonitor.tenant.repository.projection.MembershipRow;

public record MembershipResponse(long id, String name, String role) {
    public static MembershipResponse from(MembershipRow row) {
        return new MembershipResponse(row.id(), row.name(), row.role());
    }
}
