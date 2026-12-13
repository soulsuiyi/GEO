package com.geomonitor.tenant.dto;

import com.geomonitor.tenant.entity.Enterprise;

public record EnterpriseResponse(long id, String code, String name, String status) {
    public static EnterpriseResponse from(Enterprise row) {
        return new EnterpriseResponse(row.id(), row.code(), row.name(), row.status());
    }
}
