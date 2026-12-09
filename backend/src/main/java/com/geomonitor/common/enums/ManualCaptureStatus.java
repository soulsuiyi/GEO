package com.geomonitor.common.enums;

/** 人工采样单的审核状态。 */
public enum ManualCaptureStatus {
    /** 已提交，尚未产生正式采集结果。 */
    PENDING_REVIEW,
    /** 已通过，同时生成标记为人工来源的正式结果。 */
    APPROVED,
    /** 审核驳回，保留原始记录和驳回原因。 */
    REJECTED
}
