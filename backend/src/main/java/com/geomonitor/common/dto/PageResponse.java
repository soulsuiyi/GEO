package com.geomonitor.common.dto;

import java.util.List;
import java.util.function.Function;

import com.geomonitor.common.repository.projection.PageRows;

/** 当前页记录、总条数和分页参数。 */
public record PageResponse<T>(List<T> items, long total, int page, int size) {
    public static <S, T> PageResponse<T> from(PageRows<S> rows, PageRequest request, Function<S, T> mapping) {
        return new PageResponse<>(rows.items().stream().map(mapping).toList(), rows.total(),
                request.page(), request.size());
    }
}
