package com.geomonitor.collection.manual.dto;

import java.util.List;

import com.geomonitor.collection.device.dto.DeviceCaptureCitation;

/** 供审核人员回查未发布的回答和证据。 */
public record ManualCaptureDetailResponse(String answer, List<DeviceCaptureCitation> citations, boolean screenshot) {}
