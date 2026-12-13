package com.geomonitor.common.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 各业务模块共用的请求错误，保持原接口状态码和提示。 */
public final class BusinessErrors {
    private BusinessErrors() {}

    public static ResponseStatusException badRequest(String text) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,text);
    }

    public static ResponseStatusException conflict(String text) {
        return new ResponseStatusException(HttpStatus.CONFLICT,text);
    }

    public static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND,"记录不存在");
    }
}
