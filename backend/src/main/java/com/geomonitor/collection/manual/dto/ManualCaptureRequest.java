package com.geomonitor.collection.manual.dto;

import java.time.Instant;
import java.util.List;

import com.geomonitor.collection.device.dto.DeviceCaptureCitation;

/** 人工采样登记内容，采样时间必须携带时区偏移。 */
public record ManualCaptureRequest(long channelId, long questionId, Instant capturedAt, String answer,
                                   List<DeviceCaptureCitation> citations, String screenshotPng) {}
