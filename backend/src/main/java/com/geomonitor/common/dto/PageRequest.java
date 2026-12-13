package com.geomonitor.common.dto;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 列表分页参数，页码从 1 开始。 */
public record PageRequest(int page, int size) {
    public PageRequest {
        if (page < 1 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "页码须大于 0，每页条数须在 1 至 100 之间");
        }
    }

    public long offset() {
        return (long) (page - 1) * size;
    }
}
