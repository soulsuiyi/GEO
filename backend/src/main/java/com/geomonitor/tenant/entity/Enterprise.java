package com.geomonitor.tenant.entity;

/**
 * 数据库表 {@code enterprise}。保存 SaaS 企业身份和状态。
 *
 * @param id {@code id}，主键，系统自动生成。
 * @param code {@code code}，全局唯一的企业业务编码。
 * @param name {@code name}，供页面展示的名称。
 * @param status {@code status}，企业状态，ACTIVE 为启用，DISABLED 为停用。
 */
public record Enterprise(long id, String code, String name, String status) {}
