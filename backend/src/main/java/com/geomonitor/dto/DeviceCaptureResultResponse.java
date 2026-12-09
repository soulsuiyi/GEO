package com.geomonitor.dto;

import java.util.List;

/** 真实端回答原文及当前品牌有权回查的证据。 */
public record DeviceCaptureResultResponse(String answer, List<DeviceCaptureCitation> citations, boolean screenshot) {}
