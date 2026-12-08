package com.geomonitor.common.enums;

/** 账号在平台层的权限。企业内权限由企业成员关系中的角色确定。 */
public enum PlatformRole {
    /** 普通账号，使用有效的企业成员关系进入企业工作台。 */
    NONE,

    /** 平台管理员，可开通、停用企业并进行平台级管理。 */
    PLATFORM_ADMIN
}
