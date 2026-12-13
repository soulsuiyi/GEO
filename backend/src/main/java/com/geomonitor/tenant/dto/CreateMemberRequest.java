package com.geomonitor.tenant.dto;

public record CreateMemberRequest(String loginName, String password, String role) {}
