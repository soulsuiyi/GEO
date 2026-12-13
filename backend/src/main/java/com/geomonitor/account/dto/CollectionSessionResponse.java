package com.geomonitor.account.dto;

import java.time.LocalDateTime;

import com.geomonitor.account.entity.CollectionAccountSession;

/** 采集账号绑定的会话状态，不含验证令牌。 */
public record CollectionSessionResponse(long id, long enterpriseId, long accountId, long channelId,
                                        long deviceId, String sessionRef, String loginStatus,
                                        LocalDateTime verifiedAt, String lastFailureCode,
                                        LocalDateTime disabledAt, LocalDateTime probeRequestedAt) {
    public static CollectionSessionResponse from(CollectionAccountSession row) {
        return new CollectionSessionResponse(row.id(), row.enterpriseId(), row.accountId(), row.channelId(),
                row.deviceId(), row.sessionRef(), row.loginStatus(), row.verifiedAt(),
                row.lastFailureCode(), row.disabledAt(), row.probeRequestedAt());
    }
}
