ALTER TABLE user_account DROP INDEX uk_user_account_username;

CREATE TABLE user_numbering_org (
    org_code CHAR(4) PRIMARY KEY,
    college_id VARCHAR(64) NOT NULL,
    college_name VARCHAR(128) NOT NULL,
    department_name VARCHAR(128) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE college_number_sequence (
    college_id VARCHAR(64) PRIMARY KEY,
    last_serial INT NOT NULL,
    CONSTRAINT ck_college_number_sequence CHECK (last_serial BETWEEN 0 AND 99999)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
ALTER TABLE user_profile
    ADD COLUMN person_type VARCHAR(12) NULL,
    ADD COLUMN start_year SMALLINT NULL,
    ADD COLUMN issued_org_code CHAR(4) NULL,
    ADD COLUMN issued_college_id VARCHAR(64) NULL,
    ADD COLUMN source_person_key VARCHAR(128) NULL,
    ADD CONSTRAINT uk_user_profile_source_person UNIQUE (source_person_key),
    ADD CONSTRAINT fk_user_profile_issued_org FOREIGN KEY (issued_org_code) REFERENCES user_numbering_org(org_code);

CREATE TABLE audit_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_user_id BIGINT NOT NULL,
    action VARCHAR(64) NOT NULL,
    resource_type VARCHAR(32) NOT NULL,
    resource_id BIGINT NOT NULL,
    result VARCHAR(16) NOT NULL,
    before_data VARCHAR(1024) NULL,
    after_data VARCHAR(1024) NULL,
    client_ip VARCHAR(45) NULL,
    user_agent VARCHAR(512) NULL,
    trace_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE INDEX idx_users_audit_trace ON audit_log(trace_id);
CREATE INDEX idx_users_audit_actor ON audit_log(actor_user_id, created_at);
CREATE INDEX idx_users_audit_resource ON audit_log(resource_type, resource_id, created_at);

CREATE TABLE user_import_job (
    id VARCHAR(36) PRIMARY KEY,
    actor_user_id BIGINT NOT NULL,
    idempotency_key VARCHAR(64) NOT NULL,
    file_hash VARCHAR(64) NOT NULL,
    payload MEDIUMBLOB NULL,
    status VARCHAR(16) NOT NULL,
    total INT NOT NULL,
    processed INT NOT NULL DEFAULT 0,
    success INT NOT NULL DEFAULT 0,
    failed INT NOT NULL DEFAULT 0,
    trace_id VARCHAR(64) NOT NULL,
    client_ip VARCHAR(45) NULL,
    user_agent VARCHAR(512) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    completed_at TIMESTAMP(3) NULL,
    CONSTRAINT uk_import_actor_key UNIQUE(actor_user_id, idempotency_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE INDEX idx_import_status ON user_import_job(status, created_at);
CREATE INDEX idx_import_actor ON user_import_job(actor_user_id, created_at);
CREATE TABLE user_import_row (
    job_id VARCHAR(36) NOT NULL,
    record_index INT NOT NULL,
    source_line INT NOT NULL,
    status VARCHAR(10) NOT NULL,
    error_code VARCHAR(64) NULL,
    employee_no VARCHAR(64) NULL,
    user_id BIGINT UNSIGNED NULL,
    PRIMARY KEY(job_id,record_index),
    CONSTRAINT fk_import_row_job FOREIGN KEY(job_id) REFERENCES user_import_job(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
