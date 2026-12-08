package com.geomonitor.common.enums;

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
