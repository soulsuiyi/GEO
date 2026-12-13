package com.geomonitor.collection.manual.dto;

import com.geomonitor.common.enums.ManualCaptureStatus;

/** 审核结论和意见，驳回必须注明原因。 */
public record ManualCaptureDecisionRequest(ManualCaptureStatus decision, String note) {}
