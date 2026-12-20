CREATE TABLE user_account (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    must_change_password BOOLEAN NOT NULL DEFAULT TRUE,
    token_version INT NOT NULL DEFAULT 0,
    failed_login_count INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMP NULL,
    last_login_at TIMESTAMP NULL,
    version INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE role (
    id SMALLINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(16) NOT NULL UNIQUE,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE permission (
    id INT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE user_role (
    user_id BIGINT NOT NULL,
    role_id SMALLINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, role_id)
);

CREATE TABLE role_permission (
    role_id SMALLINT NOT NULL,
    permission_id INT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (role_id, permission_id)
);

CREATE TABLE user_profile (
    user_id BIGINT PRIMARY KEY,
    display_name VARCHAR(64) NOT NULL,
    phone VARCHAR(32) NULL,
    employee_no VARCHAR(64) NOT NULL UNIQUE,
    department VARCHAR(128) NULL,
    building VARCHAR(64) NULL,
    skills VARCHAR(2000) NULL,
    max_load SMALLINT NOT NULL DEFAULT 5,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE category (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    description VARCHAR(510),
    icon VARCHAR(32) NOT NULL DEFAULT 'wrench',
    sort_order INT NOT NULL DEFAULT 0,
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_category_name UNIQUE(name)
);


CREATE TABLE user_numbering_org (
    org_code CHAR(4) PRIMARY KEY,
    college_id VARCHAR(64) NOT NULL,
    college_name VARCHAR(128) NOT NULL,
    department_name VARCHAR(128) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);
CREATE TABLE college_number_sequence (
    college_id VARCHAR(64) PRIMARY KEY,
    last_serial INT NOT NULL,
    CONSTRAINT ck_college_number_sequence CHECK (last_serial BETWEEN 0 AND 99999)
);
ALTER TABLE user_profile ADD COLUMN person_type VARCHAR(12) NULL;
ALTER TABLE user_profile ADD COLUMN start_year SMALLINT NULL;
ALTER TABLE user_profile ADD COLUMN issued_org_code CHAR(4) NULL;
ALTER TABLE user_profile ADD COLUMN issued_college_id VARCHAR(64) NULL;
ALTER TABLE user_profile ADD COLUMN source_person_key VARCHAR(128) NULL;
ALTER TABLE user_profile ADD CONSTRAINT uk_user_profile_source_person UNIQUE (source_person_key);
ALTER TABLE user_profile ADD CONSTRAINT fk_user_profile_issued_org FOREIGN KEY (issued_org_code) REFERENCES user_numbering_org(org_code);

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
);
CREATE INDEX idx_users_audit_trace ON audit_log(trace_id);
CREATE INDEX idx_users_audit_actor ON audit_log(actor_user_id, created_at);
CREATE INDEX idx_users_audit_resource ON audit_log(resource_type, resource_id, created_at);

CREATE TABLE user_import_job (
    id VARCHAR(36) PRIMARY KEY,
    actor_user_id BIGINT NOT NULL,
    idempotency_key VARCHAR(64) NOT NULL,
    file_hash VARCHAR(64) NOT NULL,
    payload BLOB NULL,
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
);
CREATE INDEX idx_import_status ON user_import_job(status, created_at);
CREATE INDEX idx_import_actor ON user_import_job(actor_user_id, created_at);
CREATE TABLE user_import_row (
    job_id VARCHAR(36) NOT NULL,
    record_index INT NOT NULL,
    source_line INT NOT NULL,
    status VARCHAR(10) NOT NULL,
    error_code VARCHAR(64) NULL,
    employee_no VARCHAR(64) NULL,
    user_id BIGINT NULL,
    PRIMARY KEY(job_id,record_index),
    CONSTRAINT fk_import_row_job FOREIGN KEY(job_id) REFERENCES user_import_job(id) ON DELETE CASCADE
);

ALTER TABLE user_numbering_org ADD COLUMN person_type VARCHAR(12) NULL;
ALTER TABLE user_numbering_org ADD CONSTRAINT ck_user_numbering_org_person_type CHECK (person_type IN ('STUDENT','STAFF'));

CREATE TABLE user_building_option (
    building_code VARCHAR(64) PRIMARY KEY,
    campus_name VARCHAR(64) NOT NULL,
    zone_name VARCHAR(64) NULL,
    building_name VARCHAR(64) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

ALTER TABLE user_profile ADD COLUMN current_org_code CHAR(4) NULL;
ALTER TABLE user_profile ADD COLUMN building_code VARCHAR(64) NULL;
ALTER TABLE user_profile ADD CONSTRAINT fk_user_profile_current_org FOREIGN KEY (current_org_code) REFERENCES user_numbering_org(org_code);
ALTER TABLE user_profile ADD CONSTRAINT fk_user_profile_building FOREIGN KEY (building_code) REFERENCES user_building_option(building_code);
CREATE TABLE ticket (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_no CHAR(17) NOT NULL UNIQUE,
    reporter_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    building_code VARCHAR(64) NOT NULL,
    building VARCHAR(64) NOT NULL,
    room VARCHAR(255) NOT NULL,
    title VARCHAR(100),
    description VARCHAR(1000) NOT NULL,
    priority VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    source VARCHAR(16) NOT NULL,
    accepted BOOLEAN NOT NULL,
    created_at DATETIME(3) NOT NULL,
    sla_deadline DATETIME(3) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    overdue BOOLEAN NOT NULL DEFAULT FALSE,
    assignee_id BIGINT,
    completed_at DATETIME(3),
    FOREIGN KEY (assignee_id) REFERENCES user_account(id),
    request_key VARCHAR(64),
    request_hash CHAR(64),
    UNIQUE (reporter_id, request_key),
    FOREIGN KEY (reporter_id) REFERENCES user_account(id),
    FOREIGN KEY (category_id) REFERENCES category(id) ON DELETE RESTRICT,
    FOREIGN KEY (building_code) REFERENCES user_building_option(building_code)
);
CREATE INDEX idx_ticket_reporter_time ON ticket(reporter_id, created_at);
CREATE INDEX idx_ticket_category ON ticket(category_id);

CREATE TABLE ticket_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    action VARCHAR(24) NOT NULL,
    actor_role VARCHAR(24) NOT NULL DEFAULT 'REPORTER',
    from_status VARCHAR(24),
    to_status VARCHAR(24) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (actor_id) REFERENCES user_account(id)
);
CREATE INDEX idx_log_ticket_time ON ticket_log(ticket_id, created_at);

CREATE TABLE file_attachment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    storage_key VARCHAR(128) NOT NULL UNIQUE,
    original_name VARCHAR(255) NOT NULL,
    mime VARCHAR(100) NOT NULL,
    size_bytes INT NOT NULL,
    state VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3),
    ticket_id BIGINT,
    stage VARCHAR(16),
    FOREIGN KEY (owner_id) REFERENCES user_account(id),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id)
);
CREATE INDEX idx_file_expiry ON file_attachment(state, expires_at);
CREATE INDEX idx_file_ticket ON file_attachment(ticket_id, stage);
ALTER TABLE ticket_log ADD COLUMN remark VARCHAR(500) NULL;
CREATE TABLE ticket_collaborator (
    ticket_id BIGINT NOT NULL,
    worker_id BIGINT NOT NULL,
    PRIMARY KEY(ticket_id, worker_id),
    FOREIGN KEY(ticket_id) REFERENCES ticket(id),
    FOREIGN KEY(worker_id) REFERENCES user_account(id)
);
CREATE INDEX idx_collaborator_worker ON ticket_collaborator(worker_id, ticket_id);
CREATE INDEX idx_ticket_reporter_page ON ticket(reporter_id, created_at DESC, id DESC);
