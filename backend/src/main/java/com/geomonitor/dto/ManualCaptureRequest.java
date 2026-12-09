package com.geomonitor.dto;

import java.time.Instant;
import java.util.List;

/** 人工采样登记内容，采样时间必须携带时区偏移。 */
public record ManualCaptureRequest(long channelId, long questionId, Instant capturedAt, String answer,
                                   List<DeviceCaptureCitation> citations, String screenshotPng) {}
