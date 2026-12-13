package com.geomonitor.common.repository.projection;

import java.util.List;

/**
 * 同一查询条件下的列表分页结果。
 *
 * @param items 依照列表排序和页码查得的记录
 * @param total 相同权限范围及筛选条件下的记录总数
 */
public record PageRows<T>(List<T> items, long total) {}
