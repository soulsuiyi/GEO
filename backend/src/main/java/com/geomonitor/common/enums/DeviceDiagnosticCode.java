package com.geomonitor.common.enums;

/** 设备上报的补充诊断码，与重试所用的任务结果分开。 */
public enum DeviceDiagnosticCode {
    /** 当前设备租约已到，或剩余时间不足以执行本次操作。 */
    LEASE_EXPIRED,
    /** 采集进程配置的会话与任务绑定不一致。 */
    SESSION_MISMATCH,
    /** 浏览器或已配置的桌面客户端无法启动或找到。 */
    CLIENT_UNAVAILABLE,
    /** 访问网页端点或等待其加载失败。 */
    NAVIGATION_FAILED,
    /** 本机驱动不可用或与移动设备失去连接。 */
    DEVICE_DISCONNECTED,
    /** 未识别所需页面或控件，或定位结果不唯一。 */
    CONTROL_NOT_FOUND,
    /** 找到控件，但它不支持要求的读取、写入或点击能力。 */
    CONTROL_UNSUPPORTED,
    /** 在限定时间内未识别本轮回答完成。 */
    ANSWER_TIMEOUT,
    /** 已定位回答容器，但正文为空或超出可保存范围。 */
    ANSWER_INVALID
}
