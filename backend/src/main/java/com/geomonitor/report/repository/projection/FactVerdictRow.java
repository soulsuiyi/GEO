package com.geomonitor.report.repository.projection;

/** 报告所属人工判定关联 fact_check 的修订编号及核验结论。 */
public record FactVerdictRow(long assessmentId, long revisionId, String verdict) {}
