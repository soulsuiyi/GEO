package com.geomonitor.brand.entity;

/**
 * 数据库表 {@code brand}。保存所属企业及企业内唯一的品牌编码。
 *
 * @param id {@code id}，主键，系统自动生成。
 * @param code {@code code}，在所属企业内唯一的品牌业务编码。
 * @param name {@code name}，供页面展示的名称。
 * @param status {@code status}，品牌状态，ACTIVE 为启用，DISABLED 为停用。
 * @param domain {@code domain}，品牌官网域名
 * @param mainBusiness {@code main_business}，主营业务
 * @param mainRegion {@code main_region}，主营地域
 */
public record Brand(long id, String code, String name, String status, String domain, String mainBusiness, String mainRegion) {}
