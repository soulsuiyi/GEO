package com.geomonitor.security.dto;

public record LoginRequest(String loginName, String password, Long enterpriseId) {}
