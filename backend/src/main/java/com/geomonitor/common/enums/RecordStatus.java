package com.geomonitor.common.enums;

/** 企业、账号、成员关系和品牌的启停状态，也是问题库接受的启停操作值。 */
public enum RecordStatus {
    /** 启用或有效。问题需记录确认信息后才进入监测题集。 */
    ACTIVE,

    /** 停用，具体访问和执行限制由对应业务校验。 */
    DISABLED
}
