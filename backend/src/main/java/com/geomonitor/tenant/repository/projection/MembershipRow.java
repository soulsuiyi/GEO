package com.geomonitor.tenant.repository.projection;

/**
 * 当前账号可选企业及其企业内角色。
 *
 * @param id {@code enterprise.id}，主键，系统自动生成。
 * @param name {@code enterprise.name}，供页面展示的名称。
 * @param role {@code enterprise_member.role}，企业内角色，如企业管理员、运营、审核或只读。
 */
public record MembershipRow(long id, String name, String role) {}
