CREATE TABLE ticket (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    ticket_no CHAR(17) NOT NULL UNIQUE,
    reporter_id BIGINT UNSIGNED NOT NULL,
    category_id BIGINT UNSIGNED NOT NULL,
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
    assignee_id BIGINT UNSIGNED,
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
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT UNSIGNED NOT NULL,
    actor_id BIGINT UNSIGNED NOT NULL,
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
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT UNSIGNED NOT NULL,
    storage_key VARCHAR(128) NOT NULL UNIQUE,
    original_name VARCHAR(255) NOT NULL,
    mime VARCHAR(100) NOT NULL,
    size_bytes INT NOT NULL,
    state VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3),
    ticket_id BIGINT UNSIGNED,
    stage VARCHAR(16),
    FOREIGN KEY (owner_id) REFERENCES user_account(id),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id)
);
CREATE INDEX idx_file_expiry ON file_attachment(state, expires_at);
CREATE INDEX idx_file_ticket ON file_attachment(ticket_id, stage);
