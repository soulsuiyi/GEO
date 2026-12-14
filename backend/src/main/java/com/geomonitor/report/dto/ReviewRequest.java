package com.geomonitor.report.dto;

import java.time.LocalDateTime;
import java.util.Map;

/** 单条回答的人工判定。事实以修订 ID 定位，引用以回答内序号定位。 */
public record ReviewRequest(Boolean mentioned, Boolean recommended, Map<Long, String> facts,
                            Map<Integer, String> citations, LocalDateTime previousReview) {}
