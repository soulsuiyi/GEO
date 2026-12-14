package com.geomonitor.report.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 保留可重试编码和供应商等待时间，不向页面或日志转发响应正文。 */
final class ReviewProviderException extends ResponseStatusException {
    final String code;
    final Long retryAfter;

    ReviewProviderException(String code, Long retryAfter) {
        super(HttpStatus.BAD_GATEWAY,"核验模型调用失败");
        this.code = code;
        this.retryAfter = retryAfter;
    }
}
