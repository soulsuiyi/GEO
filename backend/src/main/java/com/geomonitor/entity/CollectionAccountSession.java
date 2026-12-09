package com.geomonitor.entity;

import java.time.LocalDateTime;

/**
 * 账号登录会话绑定，对应 collection_account_session。
 *
 * @param id 会话绑定ID
 * @param enterpriseId 所属企业ID
 * @param accountId 采集账号ID
 * @param channelId 真实端渠道ID
 * @param deviceId 采集设备ID
 * @param sessionRef 设备侧配置标识
 * @param loginStatus 登录状态
 * @param verifiedAt 最近登录确认时间
 * @param lastFailureCode 最近失败原因代码
 * @param disabledAt 解绑时间
 * @param probeRequestedAt 最近一次尚待处理的设备验证申请时间
 */
public record CollectionAccountSession(long id, long enterpriseId, long accountId, long channelId,
                                       long deviceId, String sessionRef, String loginStatus,
                                       LocalDateTime verifiedAt, String lastFailureCode, LocalDateTime disabledAt,
                                       LocalDateTime probeRequestedAt) {}
