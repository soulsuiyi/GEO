package com.geomonitor.dto;

import java.util.List;

public record ImportSummary(int inserted,List<RowError> errors) {}
