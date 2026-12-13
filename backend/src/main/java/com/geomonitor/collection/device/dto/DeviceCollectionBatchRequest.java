package com.geomonitor.collection.device.dto;

import java.util.List;

/** 明确指定真实端采样需要的渠道和已确认问题。 */
public record DeviceCollectionBatchRequest(List<Long> channelIds, List<Long> questionIds) {}
