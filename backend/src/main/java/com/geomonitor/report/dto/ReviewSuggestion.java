package com.geomonitor.report.dto;

import java.util.Map;

/** 建议只用于初评和表单预填。模型引用的片段必须可在本次回答原文中定位。 */
public record ReviewSuggestion(String model, String brand, boolean mentioned, boolean recommended,
                               String excerpt, Map<Long, Match> facts, Map<Integer, Match> citations) {
    public record Match(String verdict, String excerpt) {}
}
