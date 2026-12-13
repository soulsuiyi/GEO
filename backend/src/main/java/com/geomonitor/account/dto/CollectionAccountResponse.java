package com.geomonitor.account.dto;

import java.time.LocalDateTime;

import com.geomonitor.account.entity.CollectionAccount;

/** 采集账号的管理接口视图。 */
public record CollectionAccountResponse(long id, long enterpriseId, long platformId, String alias,
                                        String maskedIdentifier, String status, LocalDateTime createdAt,
                                        LocalDateTime updatedAt) {
    public static CollectionAccountResponse from(CollectionAccount row) {
        return new CollectionAccountResponse(row.id(), row.enterpriseId(), row.platformId(), row.alias(),
                row.maskedIdentifier(), row.status(), row.createdAt(), row.updatedAt());
    }
}
