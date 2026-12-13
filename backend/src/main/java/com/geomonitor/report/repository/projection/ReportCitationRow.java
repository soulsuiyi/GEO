package com.geomonitor.report.repository.projection;

/**
 * 报告内回答的引用记录。
 *
 * @param resultId monitor_citation.result_id，所属回答
 * @param sequenceNo monitor_citation.sequence_no，回答内顺序
 * @param url monitor_citation.source_url，引用链接
 * @param snippet monitor_citation.cited_snippet，引用片段，可空
 * @param origin monitor_citation.origin，引用来源，历史记录可空
 * @param verificationStatus monitor_citation.verification_status，核验状态
 */
public record ReportCitationRow(long resultId, int sequenceNo, String url, String snippet, String origin,
                                String verificationStatus) {}
