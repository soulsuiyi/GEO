package com.geomonitor.account.dto;

import java.util.List;

import com.geomonitor.account.entity.CollectionAccount;

/** 列表所需的授权与已确认渠道摘要。 */
public record CollectionAccountSummaryResponse(CollectionAccountResponse account, List<Long> brandIds,
                                               List<Long> confirmedChannelIds) {
    public static CollectionAccountSummaryResponse from(CollectionAccount account, List<Long> brandIds,
                                                        List<Long> confirmedChannelIds) {
        return new CollectionAccountSummaryResponse(CollectionAccountResponse.from(account), brandIds, confirmedChannelIds);
    }
}
