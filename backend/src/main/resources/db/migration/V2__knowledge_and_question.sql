CREATE TABLE brand_knowledge (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    active_revision_id BIGINT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_knowledge_scope (enterprise_id, brand_id, id),
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id),
    FOREIGN KEY (enterprise_id, created_by) REFERENCES enterprise_member (enterprise_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE knowledge_revision (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    knowledge_id BIGINT NOT NULL,
    revision_no INT NOT NULL,
    fact_content TEXT NOT NULL,
    evidence_url VARCHAR(2048) NULL,
    effective_at DATETIME(6) NULL,
    expires_at DATETIME(6) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_knowledge_revision (knowledge_id, revision_no),
    UNIQUE KEY uk_knowledge_revision_scope (knowledge_id, id),
    FOREIGN KEY (knowledge_id) REFERENCES brand_knowledge (id),
    FOREIGN KEY (created_by) REFERENCES sys_user (id),
    CHECK (revision_no > 0),
    CHECK (status IN ('DRAFT', 'PENDING', 'APPROVED', 'REJECTED')),
    CHECK (expires_at IS NULL OR effective_at IS NULL OR expires_at > effective_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE brand_knowledge
    ADD CONSTRAINT fk_knowledge_active_revision
    FOREIGN KEY (id, active_revision_id) REFERENCES knowledge_revision (knowledge_id, id);

CREATE TABLE knowledge_review (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    revision_id BIGINT NOT NULL,
    reviewer_id BIGINT NOT NULL,
    decision VARCHAR(16) NOT NULL,
    reason VARCHAR(1000) NULL,
    reviewed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (revision_id) REFERENCES knowledge_revision (id),
    FOREIGN KEY (reviewer_id) REFERENCES sys_user (id),
    CHECK (decision IN ('APPROVED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE question (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    category VARCHAR(32) NOT NULL,
    user_perspective VARCHAR(24) NOT NULL,
    intent_type VARCHAR(24) NOT NULL,
    question_text TEXT NOT NULL,
    standard_answer TEXT NULL,
    priority VARCHAR(16) NOT NULL DEFAULT 'GENERAL',
    source_type VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    confirmed_by BIGINT NULL,
    confirmed_at DATETIME(6) NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_question_scope (enterprise_id, brand_id, id),
    KEY ix_question_sampling (enterprise_id, brand_id, status, priority),
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id),
    FOREIGN KEY (enterprise_id, created_by) REFERENCES enterprise_member (enterprise_id, user_id),
    FOREIGN KEY (enterprise_id, confirmed_by) REFERENCES enterprise_member (enterprise_id, user_id),
    CHECK (priority IN ('CORE', 'GENERAL')),
    CHECK (source_type IN ('MANUAL', 'IMPORT', 'AI')),
    CHECK (status IN ('DRAFT', 'ACTIVE', 'DISABLED')),
    CHECK (status <> 'ACTIVE' OR (confirmed_by IS NOT NULL AND confirmed_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE question_fact (
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    question_id BIGINT NOT NULL,
    knowledge_id BIGINT NOT NULL,
    PRIMARY KEY (question_id, knowledge_id),
    FOREIGN KEY (enterprise_id, brand_id, question_id) REFERENCES question (enterprise_id, brand_id, id),
    FOREIGN KEY (enterprise_id, brand_id, knowledge_id) REFERENCES brand_knowledge (enterprise_id, brand_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
