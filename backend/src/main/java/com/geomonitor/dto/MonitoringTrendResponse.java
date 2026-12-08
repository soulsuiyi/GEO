package com.geomonitor.dto;

import java.time.LocalDate;

public record MonitoringTrendResponse(LocalDate day, String platform, String sourceLayer, int samples, int mentioned, int recommended) {}
