CREATE TABLE file_asset (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    object_key VARBINARY(700) NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    content_type VARCHAR(128) NULL,
    size_bytes BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'READY',
    retain_until DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_asset_scope (enterprise_id, brand_id, id),
    UNIQUE KEY uk_asset_object (object_key),
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id),
    CHECK (size_bytes >= 0),
    CHECK (status IN ('READY', 'DELETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE monitor_result (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    task_id BIGINT NOT NULL,
    source_layer VARCHAR(16) NOT NULL,
    capture_method VARCHAR(16) NOT NULL,
    question_snapshot TEXT NOT NULL,
    standard_answer_snapshot TEXT NULL,
    fact_versions_snapshot JSON NOT NULL,
    sampling_snapshot JSON NOT NULL,
    answer_full_text MEDIUMTEXT NOT NULL,
    raw_response_sha256 BINARY(32) NULL,
    model_version VARCHAR(100) NULL,
    captured_at DATETIME(6) NOT NULL,
    retain_until DATETIME(6) NULL,
    UNIQUE KEY uk_result_task (task_id),
    UNIQUE KEY uk_result_scope (enterprise_id, brand_id, id),
    KEY ix_result_scope_time (enterprise_id, brand_id, source_layer, captured_at),
    FOREIGN KEY (enterprise_id, brand_id, task_id) REFERENCES monitor_task (enterprise_id, brand_id, id),
    CHECK (source_layer IN ('API', 'REAL')),
    CHECK (capture_method IN ('AUTOMATED', 'MANUAL')),
    CHECK (capture_method <> 'MANUAL' OR source_layer = 'REAL')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE monitor_result_file (
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    result_id BIGINT NOT NULL,
    file_id BIGINT NOT NULL,
    PRIMARY KEY (result_id, file_id),
    FOREIGN KEY (enterprise_id, brand_id, result_id) REFERENCES monitor_result (enterprise_id, brand_id, id),
    FOREIGN KEY (enterprise_id, brand_id, file_id) REFERENCES file_asset (enterprise_id, brand_id, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE monitor_citation (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    result_id BIGINT NOT NULL,
    sequence_no INT NOT NULL,
    source_url VARCHAR(2048) NULL,
    cited_snippet TEXT NULL,
    verification_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    verified_by BIGINT NULL,
    verified_at DATETIME(6) NULL,
    UNIQUE KEY uk_citation_sequence (result_id, sequence_no),
    UNIQUE KEY uk_citation_result (result_id, id),
    FOREIGN KEY (result_id) REFERENCES monitor_result (id),
    FOREIGN KEY (verified_by) REFERENCES sys_user (id),
    CHECK (sequence_no > 0),
    CHECK (verification_status IN ('PENDING', 'VALID', 'INVALID'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE result_assessment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    result_id BIGINT NOT NULL,
    rule_version VARCHAR(40) NOT NULL,
    mentioned BOOLEAN NULL,
    recommended BOOLEAN NULL,
    assessed_by BIGINT NULL,
    assessed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_assessment_rule (result_id, rule_version),
    FOREIGN KEY (result_id) REFERENCES monitor_result (id),
    FOREIGN KEY (assessed_by) REFERENCES sys_user (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE fact_check (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    assessment_id BIGINT NOT NULL,
    revision_id BIGINT NOT NULL,
    verdict VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    evidence_excerpt TEXT NULL,
    checked_by BIGINT NULL,
    checked_at DATETIME(6) NULL,
    UNIQUE KEY uk_fact_check (assessment_id, revision_id),
    FOREIGN KEY (assessment_id) REFERENCES result_assessment (id),
    FOREIGN KEY (revision_id) REFERENCES knowledge_revision (id),
    FOREIGN KEY (checked_by) REFERENCES sys_user (id),
    CHECK (verdict IN ('PENDING', 'CORRECT', 'INCORRECT', 'UNDETERMINED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE gap_finding (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    result_id BIGINT NOT NULL,
    citation_id BIGINT NULL,
    gap_type VARCHAR(24) NOT NULL,
    description TEXT NOT NULL,
    evidence_excerpt TEXT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (result_id) REFERENCES monitor_result (id),
    FOREIGN KEY (result_id, citation_id) REFERENCES monitor_citation (result_id, id),
    FOREIGN KEY (created_by) REFERENCES sys_user (id),
    CHECK (gap_type IN ('NOT_SEEN', 'NOT_UNDERSTOOD', 'NOT_TRUSTED', 'NOT_ANSWERED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE metric_daily (
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    metric_date DATE NOT NULL,
    platform_id BIGINT NOT NULL,
    source_layer VARCHAR(16) NOT NULL,
    rule_version VARCHAR(40) NOT NULL,
    question_count INT UNSIGNED NOT NULL,
    mentioned_count INT UNSIGNED NOT NULL,
    recommended_count INT UNSIGNED NOT NULL,
    failed_task_count INT UNSIGNED NOT NULL,
    no_valid_question_count INT UNSIGNED NOT NULL,
    fact_checked_count INT UNSIGNED NOT NULL,
    fact_correct_count INT UNSIGNED NOT NULL,
    fact_pending_count INT UNSIGNED NOT NULL,
    citation_checked_count INT UNSIGNED NOT NULL,
    citation_valid_count INT UNSIGNED NOT NULL,
    citation_pending_count INT UNSIGNED NOT NULL,
    diagnosis_score DECIMAL(5,2) NULL,
    calculated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (enterprise_id, brand_id, metric_date, platform_id, source_layer, rule_version),
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id),
    FOREIGN KEY (platform_id) REFERENCES platform (id),
    CHECK (source_layer IN ('API', 'REAL')),
    CHECK (mentioned_count <= question_count AND recommended_count <= question_count),
    CHECK (fact_correct_count <= fact_checked_count AND citation_valid_count <= citation_checked_count),
    CHECK (diagnosis_score BETWEEN 0 AND 100)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE baseline_report (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    enterprise_id BIGINT NOT NULL,
    brand_id BIGINT NOT NULL,
    window_start DATETIME(6) NOT NULL,
    window_end DATETIME(6) NOT NULL,
    rule_version VARCHAR(40) NOT NULL,
    coverage_snapshot JSON NULL,
    metrics_snapshot JSON NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    file_id BIGINT NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (enterprise_id, brand_id) REFERENCES brand (enterprise_id, id),
    FOREIGN KEY (enterprise_id, brand_id, file_id) REFERENCES file_asset (enterprise_id, brand_id, id),
    FOREIGN KEY (enterprise_id, created_by) REFERENCES enterprise_member (enterprise_id, user_id),
    CHECK (window_end > window_start),
    CHECK (status IN ('PENDING', 'READY', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
