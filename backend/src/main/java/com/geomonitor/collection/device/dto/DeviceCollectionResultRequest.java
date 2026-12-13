package com.geomonitor.collection.device.dto;

import java.util.List;

import com.geomonitor.common.enums.DeviceDiagnosticCode;
import com.geomonitor.common.enums.DeviceTaskOutcome;

/** 执行成功时提交回答，失败时提交标准失败类型。 */
public record DeviceCollectionResultRequest(String leaseToken, String answer, String modelVersion,
                                            DeviceTaskOutcome failure, List<DeviceCaptureCitation> citations,
                                            String screenshotPng, DeviceDiagnosticCode diagnostic) {}
