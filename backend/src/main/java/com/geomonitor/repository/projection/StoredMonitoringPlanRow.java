package com.geomonitor.repository.projection;

import java.time.LocalDateTime;

public record StoredMonitoringPlanRow(String questionIds, String channelIds, int intervalDays, String status, LocalDateTime nextRunAt) {}
