package com.geomonitor.monitoring.repository.projection;

/**
 * 监测样本引用的生效事实版本，随结果保存为快照。
 *
 * @param id {@code knowledge_revision.id}，主键，系统自动生成。
 * @param factContent {@code knowledge_revision.fact_content}，本次修订保存的品牌事实正文。
 */
public record MonitoringFactRow(long id, String factContent) {}
