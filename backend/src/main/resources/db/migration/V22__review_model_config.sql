CREATE TABLE review_model_config (
    id TINYINT NOT NULL COMMENT '配置编号，平台级配置固定为 1',
    channel_id BIGINT NOT NULL COMMENT '已绑定的 API 渠道编号',
    adapter_code VARCHAR(64) NOT NULL COMMENT '保存时绑定的实现编码，改绑后须重新配置',
    model_name VARCHAR(128) NOT NULL COMMENT '核验模型名称',
    timeout_ms INT NOT NULL COMMENT '核验单次请求超时毫秒数',
    use_channel_key BOOLEAN NOT NULL COMMENT '是否复用已保存的渠道密钥',
    encrypted_key VARBINARY(2048) NULL COMMENT '独立核验密钥密文，复用渠道时为空',
    enabled BOOLEAN NOT NULL COMMENT '是否启用平台级 AI 核验',
    updated_by BIGINT NOT NULL COMMENT '最后保存的平台管理员编号',
    updated_at DATETIME(6) NOT NULL COMMENT '最后保存时间（北京时间）',
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='平台 AI 核验模型配置';
