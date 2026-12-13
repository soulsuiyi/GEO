package com.geomonitor.security.entity;

/**
 * 数据库表 {@code auth_session}。记录刷新令牌摘要、活动范围和会话撤销。
 *
 * @param id {@code id}，主键，系统自动生成。
 * @param userId {@code user_id}，关联的账号 ID。
 * @param enterpriseId {@code enterprise_id}，企业会话关联企业，平台会话为空。
 */
public record AuthSession(long id, long userId, Long enterpriseId) {}
