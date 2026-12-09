ALTER TABLE collection_device
    ADD COLUMN agent_credential_hash BINARY(32) NULL COMMENT '采集进程凭据的 SHA-256 摘要，空值表示未签发或已撤销';

ALTER TABLE collection_account_session
    MODIFY COLUMN login_status VARCHAR(24) NOT NULL DEFAULT 'PENDING'
        COMMENT '登录状态：待确认、人工已确认、设备已验证或待重新授权',
    ADD COLUMN probe_requested_at DATETIME(6) NULL COMMENT '最近一次设备登录验证申请时间，空值表示无待处理申请',
    ADD COLUMN probe_token BINARY(16) NULL COMMENT '设备领取登录验证的凭证，用于拒绝过期回写',
    ADD KEY ix_session_device_probe (enterprise_id, device_id, probe_requested_at);
