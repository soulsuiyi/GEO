package com.geomonitor.common.enums;

/** 按枚举名称校验接口传入的字符串编码，保留现有 JSON 和数据库取值。 */
public final class EnumCodes {
    private EnumCodes() {}

    public static boolean contains(String code, Enum<?>... allowed) {
        for (Enum<?> value : allowed) {
            if (value.name().equals(code)) {
                return true;
            }
        }
        return false;
    }
}
