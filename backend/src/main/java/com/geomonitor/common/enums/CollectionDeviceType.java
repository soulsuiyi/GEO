package com.geomonitor.common.enums;

/** 采集设备的执行环境，用于校验渠道和设备是否匹配。 */
public enum CollectionDeviceType {
    /** 采集电脑，可承载网页或桌面会话。 */
    PC,
    /** Android 真机。 */
    ANDROID,
    /** iOS 真机。 */
    IOS
}
