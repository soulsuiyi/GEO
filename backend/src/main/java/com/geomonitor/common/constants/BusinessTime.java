package com.geomonitor.common.constants;

import java.time.ZoneOffset;

/** 业务 DATETIME 的固定东八区偏移，与 MySQL 会话约定一致。 */
public final class BusinessTime {
    public static final ZoneOffset OFFSET = ZoneOffset.ofHours(8);

    private BusinessTime() {}
}
