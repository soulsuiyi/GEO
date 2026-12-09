package com.geomonitor.dto;

import java.util.List;

import com.geomonitor.entity.CollectionAccount;

/** 列表所需的授权与已确认渠道摘要。 */
public record CollectionAccountSummaryResponse(CollectionAccount account, List<Long> brandIds,
                                               List<Long> confirmedChannelIds) {}
