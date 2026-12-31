ALTER TABLE audit_log
    MODIFY COLUMN actor_user_id BIGINT NULL,
    MODIFY COLUMN resource_id BIGINT NULL,
    ADD COLUMN actor_kind VARCHAR(12) NULL,
    ADD COLUMN actor_roles VARCHAR(64) NULL,
    ADD COLUMN reason_code VARCHAR(48) NULL,
    ADD COLUMN operation_key CHAR(64) NULL,
    ADD CONSTRAINT uk_audit_operation_key UNIQUE (operation_key);

CREATE INDEX idx_audit_created_id ON audit_log (created_at, id);
CREATE INDEX idx_audit_action_created_id ON audit_log (action, created_at, id);

CREATE TABLE diagnostic_error (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(18) NULL,
    trace_id CHAR(32) NOT NULL,
    source_kind VARCHAR(8) NOT NULL,
    error_kind VARCHAR(32) NOT NULL,
    route_code VARCHAR(32) NOT NULL,
    occurred_at TIMESTAMP(3) NOT NULL,
    expires_at TIMESTAMP(3) NOT NULL,
    CONSTRAINT uk_diagnostic_code UNIQUE (code),
    CONSTRAINT ck_diagnostic_source CHECK (source_kind IN ('CLIENT','SERVER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE INDEX idx_diagnostic_trace_time ON diagnostic_error (trace_id, occurred_at, id);
CREATE INDEX idx_diagnostic_expiry ON diagnostic_error (expires_at, id);
