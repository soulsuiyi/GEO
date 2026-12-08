package com.geomonitor.dto;

public record LoginRequest(String loginName, String password, Long enterpriseId) {}
