package com.geomonitor.brand.dto;

import com.geomonitor.brand.entity.Brand;

public record BrandResponse(long id, String code, String name, String status, String domain, String mainBusiness, String mainRegion) {
    public static BrandResponse from(Brand row) {
        return new BrandResponse(row.id(), row.code(), row.name(), row.status(), row.domain(), row.mainBusiness(), row.mainRegion());
    }
}
