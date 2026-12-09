package com.geomonitor.common.enums;

/** 设备对已绑定平台会话的验证结果。 */
public enum DeviceLoginProbeOutcome {
    /** 已进入可提问页面。 */
    VERIFIED,
    /** 需要登录或处理人工验证。 */
    LOGIN_REQUIRED,
    /** 页面、网络或设备暂不可用，未得到登录结论。 */
    CHECK_FAILED
}
