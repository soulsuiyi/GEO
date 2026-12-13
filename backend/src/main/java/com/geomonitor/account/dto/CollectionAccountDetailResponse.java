package com.geomonitor.account.dto;

import java.util.List;

import com.geomonitor.account.entity.CollectionAccount;
import com.geomonitor.account.entity.CollectionAccountSession;
import com.geomonitor.account.repository.projection.CollectionAttemptRow;

/** 采集账号详情，包含有效绑定、品牌和最近执行记录。 */
public record CollectionAccountDetailResponse(CollectionAccountResponse account, List<Long> brandIds,
                                              List<CollectionSessionResponse> sessions,
                                              List<CollectionAttemptResponse> attempts) {
    public static CollectionAccountDetailResponse from(CollectionAccount account, List<Long> brandIds,
                                                       List<CollectionAccountSession> sessions,
                                                       List<CollectionAttemptRow> attempts) {
        return new CollectionAccountDetailResponse(CollectionAccountResponse.from(account), brandIds,
                sessions.stream().map(CollectionSessionResponse::from).toList(),
                attempts.stream().map(CollectionAttemptResponse::from).toList());
    }
}
