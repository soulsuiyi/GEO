package com.geomonitor.common.enums;

/** 品牌事实修订版本的编辑和审核状态。 */
public enum KnowledgeRevisionStatus {
    /** 草稿，可以编辑并提交审核。 */
    DRAFT,

    /** 待审核，只有处于该状态的版本可以通过或驳回。 */
    PENDING,

    /** 审核通过，仍需满足生效时间和失效时间条件才会用于采集。 */
    APPROVED,

    /** 审核驳回，该版本不能用于采集。 */
    REJECTED
}
