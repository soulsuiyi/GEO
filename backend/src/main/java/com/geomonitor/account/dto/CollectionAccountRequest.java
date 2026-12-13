package com.geomonitor.account.dto;

/** 新增与编辑采集账号的输入，编辑时平台固定。 */
public record CollectionAccountRequest(Long platformId, String alias, String maskedIdentifier, String status) {}
