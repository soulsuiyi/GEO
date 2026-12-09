package com.geomonitor.repository.projection;

import java.time.LocalDateTime;

/** 当前企业品牌的设备采集批次摘要。 */
public record DeviceBatchRow(long id, LocalDateTime createdAt, int total, int succeeded, int failed, boolean web) {}
