CREATE TABLE channel_api_key (
    channel_id BIGINT NOT NULL PRIMARY KEY COMMENT '对应的平台 API 渠道ID',
    adapter_code VARCHAR(64) NOT NULL COMMENT '配置密钥时绑定的采集实现编码',
    encrypted_key VARBINARY(2048) NULL COMMENT 'AES GCM 随机 nonce 与认证密文，空表示已清除并禁止环境变量回退'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='渠道 API 密钥加密配置';
