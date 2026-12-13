package com.geomonitor.spreadsheet.dto;

import java.util.List;

public record ImportSummary(int inserted,List<RowError> errors) {}
