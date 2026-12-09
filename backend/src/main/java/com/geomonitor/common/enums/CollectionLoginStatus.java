package com.geomonitor.common.enums;

/** 设备绑定的登录状态，独立于账号启停和设备忙闲。 */
public enum CollectionLoginStatus {
    /** 绑定后等待确认设备上的登录状态。 */
    PENDING,
    /** 管理员在设备上检查并确认登录。 */
    MANUAL_CONFIRMED,
    /** 设备验证已进入目标平台的提问页面。 */
    VERIFIED,
    /** 设备登录过期或需处理验证码。 */
    REAUTH_REQUIRED
}
