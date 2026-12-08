package com.geomonitor.common.enums;

/** 企业成员在所属企业内的角色，服务端结合当前企业和有效成员关系校验权限。 */
public enum EnterpriseRole {
    /** 企业管理员，负责本企业成员和品牌管理，也可操作企业业务及审核事实。 */
    ENTERPRISE_ADMIN,

    /** 运营人员，可维护知识库和题库并发起监测。 */
    OPERATOR,

    /** 审核人员，可审核品牌事实并记录诊断缺口。 */
    REVIEWER,

    /** 只读成员，可查看本企业授权范围内的数据和报告。 */
    VIEWER
}
