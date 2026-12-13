package com.geomonitor.collection.device.repository.projection;

/**
 * 按 {@code monitor_citation.sequence_no} 返回的采集引用。
 *
 * @param url {@code monitor_citation.source_url}，页面上的引用链接
 * @param snippet {@code monitor_citation.cited_snippet}，页面可见文字，可为空
 * @param origin {@code monitor_citation.origin}，引用来源，可为空
 * @param verificationStatus {@code monitor_citation.verification_status}，引用核验状态
 */
public record DeviceCaptureCitationRow(String url, String snippet, String origin, String verificationStatus) {}
