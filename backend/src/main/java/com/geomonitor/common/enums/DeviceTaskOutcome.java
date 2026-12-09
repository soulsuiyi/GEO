package com.geomonitor.common.enums;

/** 设备采集进程可以主动上报的非成功结果。 */
public enum DeviceTaskOutcome {
    /** 登录已经失效，暂停会话并重新匹配任务。 */
    LOGIN_REQUIRED,
    /** 页面或设备临时不可用，允许有限重试。 */
    TEMPORARY_FAILURE,
    /** 渠道无法执行本次采样，结束任务。 */
    PERMANENT_FAILURE
}
