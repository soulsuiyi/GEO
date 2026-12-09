package com.geomonitor.repository;

import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;

import com.geomonitor.dto.PageRequest;
import com.geomonitor.repository.projection.PageRows;

/** 使用同一组 SQL 条件统计总数和查询当页，排序和列名由仓储提供。 */
final class PageQueries {
    private PageQueries() {}

    static <T> PageRows<T> select(JdbcClient db, String columns, String scope, String order,
                                  Map<String, ?> filters, PageRequest page, Class<T> resultType) {
        long total = db.sql("SELECT COUNT(*) " + scope).params(filters).query(Long.class).single();
        var rows = db.sql("SELECT " + columns + " " + scope + " " + order + " LIMIT :size OFFSET :offset")
                .params(filters).param("size", page.size()).param("offset", page.offset()).query(resultType).list();
        return new PageRows<>(rows, total);
    }
}
