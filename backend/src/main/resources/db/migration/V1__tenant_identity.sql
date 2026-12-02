CREATE TABLE enterprise (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(150) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_enterprise_code (code),
    CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE sys_user (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    login_name VARCHAR(128) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    platform_role VARCHAR(24) NOT NULL DEFAULT 'NONE',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_user_login (login_name),
    CHECK (status IN ('ACTIVE', 'DISABLED')),
    CHECK (platform_role IN ('NONE', 'PLATFORM_ADMIN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE enterprise_member (
    enterprise_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role VARCHAR(24) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (enterprise_id, user_id),
    FOREIGN KEY (enterprise_id) REFERENCES enterprise (id),
    FOREIGN KEY (user_id) REFERENCES sys_user (id),
    CHECK (role IN ('ENTERPRISE_ADMIN', 'OPERATOR', 'REVIEWER', 'VIEWER')),
    CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE auth_session (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    enterprise_id BIGINT NULL,
    session_scope VARCHAR(16) NOT NULL,
    refresh_token_hash BINARY(32) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    revoked_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_refresh_hash (refresh_token_hash),
    FOREIGN KEY (user_id) REFERENCES sys_user (id),
    FOREIGN KEY (enterprise_id, user_id) REFERENCES enterprise_member (enterprise_id, user_id),
    CHECK ((session_scope = 'ENTERPRISE' AND enterprise_id IS NOT NULL)
        OR (session_scope = 'PLATFORM' AND enterprise_id IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE brand (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(150) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_brand_code (enterprise_id, code),
    UNIQUE KEY uk_brand_scope (enterprise_id, id),
    FOREIGN KEY (enterprise_id) REFERENCES enterprise (id),
    CHECK (status IN ('ACTIVE', 'DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE operation_audit (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NULL,
    brand_id BIGINT NULL,
    actor_user_id BIGINT NULL,
    action VARCHAR(64) NOT NULL,
    object_type VARCHAR(48) NOT NULL,
    object_id BIGINT NULL,
    outcome VARCHAR(16) NOT NULL,
    trace_id VARCHAR(64) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    KEY ix_audit_scope_time (enterprise_id, created_at),
    FOREIGN KEY (enterprise_id) REFERENCES enterprise (id),
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id),
    FOREIGN KEY (actor_user_id) REFERENCES sys_user (id),
    CHECK (brand_id IS NULL OR enterprise_id IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
