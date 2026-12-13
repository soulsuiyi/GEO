package com.geomonitor.account.entity;

import java.time.LocalDateTime;

/**
 * 账号登录会话绑定，对应 collection_account_session。
 *
 * @param id {@code id}，会话绑定ID
 * @param enterpriseId {@code enterprise_id}，所属企业ID
 * @param accountId {@code account_id}，采集账号ID
 * @param channelId {@code channel_id}，真实端渠道ID
 * @param deviceId {@code device_id}，采集设备ID
 * @param sessionRef {@code session_ref}，设备侧配置标识，禁止存放凭据
 * @param loginStatus {@code login_status}，待确认、人工已确认、设备已验证或待重新授权
 * @param verifiedAt {@code verified_at}，最近一次人工或设备成功确认时间
 * @param lastFailureCode {@code last_failure_code}，最近失败的状态或诊断码，未发生时为空
 * @param disabledAt {@code disabled_at}，解绑时间，空值表示绑定有效
 * @param probeRequestedAt {@code probe_requested_at}，设备验证申请时间，空值表示无待处理申请
 */
public record CollectionAccountSession(long id, long enterpriseId, long accountId, long channelId,
                                       long deviceId, String sessionRef, String loginStatus,
                                       LocalDateTime verifiedAt, String lastFailureCode, LocalDateTime disabledAt,
                                       LocalDateTime probeRequestedAt) {}
