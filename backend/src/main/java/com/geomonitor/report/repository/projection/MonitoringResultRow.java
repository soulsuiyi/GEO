package com.geomonitor.report.repository.projection;

import java.time.LocalDateTime;

/**
 * 报告的回答明细，包含平台名和该结果的首条引用。
 *
 * @param id {@code monitor_result.id}，主键，系统自动生成。
 * @param platform {@code platform.name}，供页面展示的名称。
 * @param sourceLayer {@code monitor_result.source_layer}，来源层，API 为接口采集，REAL 为真实端采集。
 * @param questionSnapshot {@code monitor_result.question_snapshot}，实际执行采集时的问题文本快照。
 * @param answerFullText {@code monitor_result.answer_full_text}，采集到的回答全文。
 * @param captureMethod {@code monitor_result.capture_method}，实际采集方式。
 * @param modelVersion {@code monitor_result.model_version}，平台返回的模型版本。
 * @param capturedAt {@code monitor_result.captured_at}，实际取得回答的时间。
 * @param sourceUrl {@code monitor_citation.source_url}，引用指向的来源链接，无法取得时为空。无引用时为空。
 * @param citedSnippet {@code monitor_citation.cited_snippet}，引用对应的原文片段，无法取得时为空。无引用时为空。
 */
public record MonitoringResultRow(long id, String platform, String sourceLayer, String questionSnapshot, String answerFullText,
                         LocalDateTime capturedAt, String sourceUrl, String citedSnippet, String captureMethod, String modelVersion) {}
