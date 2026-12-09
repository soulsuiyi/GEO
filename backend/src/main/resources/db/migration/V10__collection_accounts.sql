ALTER TABLE collection_device
    ADD COLUMN enterprise_id BIGINT NULL COMMENT '设备所属企业，未核实归属的历史设备不开放绑定',
    ADD KEY ix_collection_device_enterprise (enterprise_id, status, id);

ALTER TABLE platform_channel
    ADD COLUMN device_type VARCHAR(24) NULL COMMENT '账号渠道要求的设备类型，API 与历史模拟渠道为空';

INSERT INTO platform_channel (platform_id, code, source_layer, device_type)
SELECT p.id, endpoint.code, 'REAL', endpoint.device_type
FROM platform p
CROSS JOIN (
    SELECT 'WEB' AS code, 'PC' AS device_type
    UNION ALL SELECT 'APP_ANDROID', 'ANDROID'
    UNION ALL SELECT 'APP_IOS', 'IOS'
    UNION ALL SELECT 'DESKTOP_WINDOWS', 'PC'
) endpoint;

CREATE TABLE collection_account (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '采集账号ID',
    enterprise_id BIGINT NOT NULL COMMENT '所属企业ID',
    platform_id BIGINT NOT NULL COMMENT '目标平台ID',
    alias VARCHAR(100) NOT NULL COMMENT '账号管理别名',
    masked_identifier VARCHAR(80) NULL COMMENT '账号脱敏标识',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT '账号状态：ACTIVE启用、DISABLED停用',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '创建时间',
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6) COMMENT '更新时间',
    KEY ix_collection_account_scope (enterprise_id, platform_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='企业采集账号';

CREATE TABLE collection_account_session (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '登录会话绑定ID',
    enterprise_id BIGINT NOT NULL COMMENT '所属企业ID',
    account_id BIGINT NOT NULL COMMENT '采集账号ID',
    channel_id BIGINT NOT NULL COMMENT '真实端渠道ID',
    device_id BIGINT NOT NULL COMMENT '采集设备ID',
    session_ref VARCHAR(100) NOT NULL COMMENT '采集设备生成的配置标识，禁止存放凭据',
    login_status VARCHAR(24) NOT NULL DEFAULT 'PENDING' COMMENT '登录状态：待验证、人工已确认、待重新授权',
    verified_at DATETIME(6) NULL COMMENT '最近一次登录确认时间',
    last_failure_code VARCHAR(64) NULL COMMENT '最近一次失败原因代码',
    disabled_at DATETIME(6) NULL COMMENT '解绑时间，空值表示绑定有效',
    UNIQUE KEY uk_account_channel_device (account_id, channel_id, device_id),
    KEY ix_session_enterprise_channel (enterprise_id, channel_id, login_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='企业采集账号登录会话';

CREATE TABLE collection_account_brand (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '品牌授权ID',
    enterprise_id BIGINT NOT NULL COMMENT '所属企业ID',
    account_id BIGINT NOT NULL COMMENT '采集账号ID',
    brand_id BIGINT NOT NULL COMMENT '获准使用账号的品牌ID',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '授权创建时间',
    UNIQUE KEY uk_collection_account_brand (enterprise_id, account_id, brand_id),
    KEY ix_collection_brand_account (enterprise_id, brand_id, account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='采集账号品牌授权';

ALTER TABLE monitor_attempt
    ADD COLUMN collection_account_id BIGINT NULL COMMENT '本次执行使用的企业采集账号ID',
    ADD COLUMN collection_session_id BIGINT NULL COMMENT '本次执行使用的采集账号会话ID',
    ADD KEY ix_attempt_collection_account (collection_account_id, id);
