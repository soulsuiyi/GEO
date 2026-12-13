package com.geomonitor.security.entity;

/**
 * 数据库表 {@code sys_user}。保存登录身份、凭据摘要及平台角色。
 *
 * @param id {@code id}，主键，系统自动生成。
 * @param loginName {@code login_name}，全局唯一的账号登录名。
 * @param passwordHash {@code password_hash}，用于验证用户口令的哈希值。
 * @param status {@code status}，账号状态，ACTIVE 为启用，DISABLED 为停用。
 * @param platformRole {@code platform_role}，平台角色，NONE 为普通账号，PLATFORM_ADMIN 为平台管理员。
 */
public record UserAccount(long id, String loginName, String passwordHash, String status, String platformRole) {}
