CREATE TABLE platform (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(48) NOT NULL,
    name VARCHAR(100) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE KEY uk_platform_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE platform_channel (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    platform_id BIGINT NOT NULL,
    code VARCHAR(48) NOT NULL,
    source_layer VARCHAR(16) NOT NULL,
    endpoint_url VARCHAR(2048) NULL,
    secret_ref VARCHAR(255) NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE KEY uk_channel_code (platform_id, code),
    FOREIGN KEY (platform_id) REFERENCES platform (id),
    CHECK (source_layer IN ('API', 'REAL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE monitor_config (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NULL,
    brand_id BIGINT NULL,
    scope_enterprise BIGINT GENERATED ALWAYS AS (COALESCE(enterprise_id, 0)) STORED,
    scope_brand BIGINT GENERATED ALWAYS AS (COALESCE(brand_id, 0)) STORED,
    config_key VARCHAR(64) NOT NULL,
    config_value JSON NOT NULL,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_config_scope (scope_enterprise, scope_brand, config_key),
    FOREIGN KEY (enterprise_id) REFERENCES enterprise (id),
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id),
    CHECK (brand_id IS NULL OR enterprise_id IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE brand_monitor_lifecycle (
    brand_id BIGINT NOT NULL PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    closed_at DATETIME(6) NULL,
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE monitor_batch (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    trigger_type VARCHAR(16) NOT NULL,
    batch_key VARCHAR(128) NOT NULL,
    window_start DATETIME(6) NOT NULL,
    window_end DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_batch_scope (enterprise_id, brand_id, id),
    UNIQUE KEY uk_batch_key (enterprise_id, brand_id, batch_key),
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id),
    CHECK (window_end > window_start),
    CHECK (trigger_type IN ('SCHEDULED', 'MANUAL'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE monitor_task (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    batch_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    channel_id BIGINT NOT NULL,
    round_no INT NOT NULL,
    scheduled_at DATETIME(6) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    dispatched_at DATETIME(6) NULL,
    next_retry_at DATETIME(6) NULL,
    started_at DATETIME(6) NULL,
    completed_at DATETIME(6) NULL,
    lease_token BINARY(16) NULL,
    lease_expires_at DATETIME(6) NULL,
    outcome_code VARCHAR(64) NULL,
    query_params JSON NULL,
    UNIQUE KEY uk_task_scope (enterprise_id, brand_id, id),
    UNIQUE KEY uk_task_round (batch_id, question_id, channel_id, round_no),
    KEY ix_task_dispatch (status, dispatched_at, scheduled_at),
    KEY ix_task_retry (status, next_retry_at),
    KEY ix_task_lease (status, lease_expires_at),
    FOREIGN KEY (enterprise_id, brand_id, batch_id) REFERENCES monitor_batch (enterprise_id, brand_id, id),
    FOREIGN KEY (enterprise_id, brand_id, question_id) REFERENCES question (enterprise_id, brand_id, id),
    FOREIGN KEY (channel_id) REFERENCES platform_channel (id),
    CHECK (round_no > 0),
    CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'RETRY_WAIT', 'PAUSED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE collection_device (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    device_code VARCHAR(100) NOT NULL,
    device_type VARCHAR(24) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
    lease_token BINARY(16) NULL,
    lease_expires_at DATETIME(6) NULL,
    UNIQUE KEY uk_device_code (device_code),
    CHECK (device_type IN ('PC', 'ANDROID', 'IOS')),
    CHECK (status IN ('ENABLED', 'PAUSED', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE monitor_attempt (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    attempt_no INT NOT NULL,
    device_id BIGINT NULL,
    status VARCHAR(16) NOT NULL,
    error_code VARCHAR(64) NULL,
    error_message VARCHAR(1000) NULL,
    started_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6) NULL,
    duration_ms BIGINT NULL,
    UNIQUE KEY uk_attempt_no (task_id, attempt_no),
    FOREIGN KEY (task_id) REFERENCES monitor_task (id),
    FOREIGN KEY (device_id) REFERENCES collection_device (id),
    CHECK (attempt_no > 0),
    CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'PAUSED', 'EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO platform (code, name) VALUES
    ('DOUBAO', '豆包'), ('QWEN', '通义千问'), ('DEEPSEEK', 'DeepSeek');

INSERT INTO platform_channel (platform_id, code, source_layer)
SELECT id, 'REAL', 'REAL' FROM platform;
INSERT INTO platform_channel (platform_id, code, source_layer)
SELECT id, 'API', 'API' FROM platform WHERE code IN ('QWEN', 'DEEPSEEK');

INSERT INTO monitor_config (config_key, config_value) VALUES
    ('engine_count_min', CAST('5' AS JSON)),
    ('single_engine_ratio_max', CAST('0.8' AS JSON)),
    ('per_question_sample_min', CAST('30' AS JSON)),
    ('data_retention_years', CAST('3' AS JSON)),
    ('api_retry_max', CAST('3' AS JSON)),
    ('api_timeout_ms', CAST('30000' AS JSON)),
    ('real_core_interval_days', CAST('1' AS JSON)),
    ('real_general_interval_days', CAST('7' AS JSON));
