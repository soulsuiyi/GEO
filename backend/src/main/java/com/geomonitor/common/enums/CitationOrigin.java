package com.geomonitor.common.enums;

/** 记录引用如何进入系统，核验状态由独立字段维护。 */
public enum CitationOrigin {
    /** 供应商响应的结构化引用字段。 */
    API_STRUCTURED,
    /** 来自回答正文的来源链接与引文，初始待核验。 */
    MODEL_TEXT,
    /** 采集代理从真实端页面取得的引用。 */
    DEVICE_PAGE,
    /** 登记人随人工采样提交的证据。 */
    MANUAL,
    /** 模拟采集构造的引用。 */
    SIMULATED
}
