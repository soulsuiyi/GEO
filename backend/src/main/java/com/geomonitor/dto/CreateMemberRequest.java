package com.geomonitor.dto;

public record CreateMemberRequest(String loginName, String password, String role) {}
