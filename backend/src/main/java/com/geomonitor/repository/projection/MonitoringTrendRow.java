package com.geomonitor.repository.projection;

import java.time.LocalDate;

public record MonitoringTrendRow(LocalDate day, String platform, String sourceLayer, int samples, int mentioned, int recommended) {}
