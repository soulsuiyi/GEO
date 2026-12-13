package com.geomonitor.evidence.dto;

/** 回答引用及其独立核验状态。 */
public record CitationEvidenceResponse(String url, String snippet, String origin, String verificationStatus) {}
