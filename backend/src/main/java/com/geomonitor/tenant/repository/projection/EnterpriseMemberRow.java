package com.geomonitor.tenant.repository.projection;

/**
 * 企业成员列表，同一行包含成员关系和其账号信息。
 *
 * @param id {@code sys_user.id}，主键，系统自动生成。
 * @param loginName {@code sys_user.login_name}，全局唯一的账号登录名。
 * @param role {@code enterprise_member.role}，企业内角色，如企业管理员、运营、审核或只读。
 * @param status {@code enterprise_member.status}，成员关系状态，ACTIVE 为有效，DISABLED 为停用。
 */
public record EnterpriseMemberRow(long id, String loginName, String role, String status) {}
