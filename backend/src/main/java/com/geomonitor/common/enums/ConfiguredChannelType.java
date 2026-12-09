package com.geomonitor.common.enums;

/** 平台配置页支持的渠道类型及其设备要求。 */
public enum ConfiguredChannelType {
    /** 通过供应商接口采集，无需设备会话。 */
    API("API", null),
    /** 使用网页会话采集。 */
    WEB("REAL", "PC"),
    /** 使用 Android 会话采集。 */
    APP_ANDROID("REAL", "ANDROID"),
    /** 使用 iOS 会话采集。 */
    APP_IOS("REAL", "IOS"),
    /** 使用 Windows 客户端会话采集。 */
    DESKTOP_WINDOWS("REAL", "PC");

    private final String layer;
    private final String device;

    ConfiguredChannelType(String layer, String device) {
        this.layer = layer;
        this.device = device;
    }

    public String layer() { return layer; }
    public String device() { return device; }
}
