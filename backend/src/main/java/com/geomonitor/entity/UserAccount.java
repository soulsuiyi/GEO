package com.geomonitor.entity;

public record UserAccount(long id, String loginName, String passwordHash, String status, String platformRole) {}
