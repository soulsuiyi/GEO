package com.geomonitor.dto;

import java.util.List;

/** 供审核人员回查未发布的回答和证据。 */
public record ManualCaptureDetailResponse(String answer, List<DeviceCaptureCitation> citations, boolean screenshot) {}
