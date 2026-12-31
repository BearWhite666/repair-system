-- 知识库（首版无业务种子）：独立发件箱、不可变版本、脱敏反馈。
CREATE TABLE kb_entry (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    kind VARCHAR(8) NOT NULL,
    lifecycle VARCHAR(12) NOT NULL,
    revision INT UNSIGNED NOT NULL,
    latest_version INT UNSIGNED NOT NULL,
    active_version INT UNSIGNED NULL,
    draft_version INT UNSIGNED NULL,
    projection_revision INT UNSIGNED NULL,
    draft_category_id BIGINT UNSIGNED NULL,
    draft_normalized_name VARCHAR(100) NULL,
    primary_category_id BIGINT UNSIGNED NOT NULL,
    normalized_name VARCHAR(100) NULL,
    sort_order INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_kb_entry_name (kind, primary_category_id, normalized_name),
    UNIQUE KEY uk_kb_entry_draft_name (kind, draft_category_id, draft_normalized_name),
    KEY idx_kb_entry_visibility (kind, lifecycle, primary_category_id, sort_order, id),
    CONSTRAINT fk_kb_entry_draft_category FOREIGN KEY (draft_category_id) REFERENCES category (id),
    CONSTRAINT fk_kb_entry_category FOREIGN KEY (primary_category_id) REFERENCES category (id),
    CONSTRAINT chk_kb_entry_kind CHECK (kind IN ('FAQ', 'ACTION')),
    CONSTRAINT chk_kb_entry_lifecycle CHECK (lifecycle IN ('DRAFT', 'PUBLISHED', 'DISABLED', 'DELETED')),
    CONSTRAINT chk_kb_entry_active CHECK ((lifecycle = 'PUBLISHED') = (active_version IS NOT NULL)),
    CONSTRAINT chk_kb_entry_name CHECK ((lifecycle = 'DELETED') = (normalized_name IS NULL)),
    CONSTRAINT chk_kb_entry_draft CHECK (lifecycle <> 'DRAFT' OR draft_version IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE kb_entry_version (
    entry_id BIGINT UNSIGNED NOT NULL,
    version INT UNSIGNED NOT NULL,
    title VARCHAR(100) NOT NULL,
    normalized_title VARCHAR(100) NOT NULL,
    primary_category_id BIGINT UNSIGNED NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    source_reference VARCHAR(255) NOT NULL,
    verification_note VARCHAR(500) NOT NULL,
    action_template VARCHAR(32) NULL,
    action_risk VARCHAR(16) NULL,
    tools_used VARCHAR(500) NOT NULL DEFAULT '',
    user_doable TINYINT(1) NOT NULL DEFAULT 0,
    approved TINYINT(1) NOT NULL DEFAULT 0,
    author_id BIGINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL,
    published_at DATETIME(3) NULL,
    PRIMARY KEY (entry_id, version),
    KEY idx_kb_version_category (primary_category_id, entry_id, version),
    CONSTRAINT fk_kb_version_entry FOREIGN KEY (entry_id) REFERENCES kb_entry (id),
    CONSTRAINT fk_kb_version_category FOREIGN KEY (primary_category_id) REFERENCES category (id),
    CONSTRAINT fk_kb_version_author FOREIGN KEY (author_id) REFERENCES user_account (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE kb_version_category (
    entry_id BIGINT UNSIGNED NOT NULL,
    version INT UNSIGNED NOT NULL,
    category_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (entry_id, version, category_id),
    KEY idx_kb_scope_category (category_id, entry_id, version),
    CONSTRAINT fk_kb_scope_version FOREIGN KEY (entry_id, version) REFERENCES kb_entry_version (entry_id, version),
    CONSTRAINT fk_kb_scope_category FOREIGN KEY (category_id) REFERENCES category (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE kb_version_action (
    entry_id BIGINT UNSIGNED NOT NULL,
    version INT UNSIGNED NOT NULL,
    step_order INT UNSIGNED NOT NULL,
    action_id BIGINT UNSIGNED NOT NULL,
    action_version INT UNSIGNED NOT NULL,
    PRIMARY KEY (entry_id, version, step_order),
    UNIQUE KEY uk_kb_version_action (entry_id, version, action_id),
    KEY idx_kb_action_used (action_id, action_version),
    CONSTRAINT fk_kb_ref_faq FOREIGN KEY (entry_id, version) REFERENCES kb_entry_version (entry_id, version),
    CONSTRAINT fk_kb_ref_action FOREIGN KEY (action_id, action_version) REFERENCES kb_entry_version (entry_id, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE kb_version_term (
    entry_id BIGINT UNSIGNED NOT NULL,
    version INT UNSIGNED NOT NULL,
    normalized_term VARCHAR(100) NOT NULL,
    PRIMARY KEY (entry_id, version, normalized_term),
    CONSTRAINT fk_kb_term_version FOREIGN KEY (entry_id, version) REFERENCES kb_entry_version (entry_id, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE kb_index_job (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    entry_id BIGINT UNSIGNED NOT NULL,
    target_revision INT UNSIGNED NOT NULL,
    operation VARCHAR(12) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    attempts INT UNSIGNED NOT NULL DEFAULT 0,
    trace_id VARCHAR(32) NOT NULL,
    next_attempt_at DATETIME(3) NOT NULL,
    lease_token VARCHAR(36) NULL,
    lease_until DATETIME(3) NULL,
    error_code VARCHAR(32) NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_kb_job_revision (entry_id, target_revision),
    KEY idx_kb_job_poll (status, next_attempt_at, id),
    CONSTRAINT fk_kb_job_entry FOREIGN KEY (entry_id) REFERENCES kb_entry (id),
    CONSTRAINT chk_kb_job_status CHECK (status IN ('PENDING', 'SYNCED', 'FAILED')),
    CONSTRAINT chk_kb_job_operation CHECK (operation IN ('UPSERT', 'REMOVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE kb_search_term (
    entry_id BIGINT UNSIGNED NOT NULL,
    target_revision INT UNSIGNED NOT NULL,
    normalized_term VARCHAR(100) NOT NULL,
    PRIMARY KEY (entry_id, target_revision, normalized_term),
    CONSTRAINT fk_kb_projection_entry FOREIGN KEY (entry_id) REFERENCES kb_entry (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE kb_feedback_event (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    subject_key CHAR(64) NOT NULL,
    event_key VARCHAR(64) NOT NULL,
    context_key CHAR(64) NOT NULL,
    event_type VARCHAR(12) NOT NULL,
    faq_id BIGINT UNSIGNED NULL,
    faq_version INT UNSIGNED NULL,
    category_id BIGINT UNSIGNED NULL,
    topic_code VARCHAR(20) NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_kb_feedback_event (subject_key, event_key),
    UNIQUE KEY uk_kb_feedback_context (subject_key, context_key, event_type),
    KEY idx_kb_feedback_popular (event_type, faq_id, faq_version, created_at),
    KEY idx_kb_feedback_rate (subject_key, created_at),
    KEY idx_kb_feedback_stats (created_at, event_type, category_id),
    CONSTRAINT fk_kb_feedback_version FOREIGN KEY (faq_id, faq_version) REFERENCES kb_entry_version (entry_id, version),
    CONSTRAINT fk_kb_feedback_category FOREIGN KEY (category_id) REFERENCES category (id),
    CONSTRAINT chk_kb_feedback_type CHECK (event_type IN ('VIEW', 'UNRESOLVED', 'MISS')),
    CONSTRAINT chk_kb_feedback_scope CHECK (
        (event_type = 'MISS' AND faq_id IS NULL AND faq_version IS NULL AND topic_code IS NOT NULL)
        OR (event_type <> 'MISS' AND faq_id IS NOT NULL AND faq_version IS NOT NULL AND topic_code IS NULL)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
