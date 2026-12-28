ALTER TABLE ticket_log MODIFY COLUMN actor_id BIGINT UNSIGNED NULL;
ALTER TABLE ticket_log ADD CONSTRAINT ck_ticket_log_actor CHECK (
    (actor_role = 'SYSTEM' AND actor_id IS NULL) OR (actor_role <> 'SYSTEM' AND actor_id IS NOT NULL)
);
CREATE INDEX idx_ticket_dispatch_queue ON ticket(status, priority, created_at, id);
CREATE INDEX idx_ticket_worker_load ON ticket(assignee_id, status);

CREATE TABLE dispatch_worker_profile (
    worker_id BIGINT UNSIGNED PRIMARY KEY,
    on_duty BOOLEAN NOT NULL DEFAULT FALSE,
    duty_changed_at TIMESTAMP(3),
    max_load INT NOT NULL DEFAULT 5 CHECK (max_load BETWEEN 1 AND 100),
    version INT NOT NULL DEFAULT 0,
    historical_rating DECIMAL(3,2) CHECK (historical_rating BETWEEN 1 AND 5),
    FOREIGN KEY (worker_id) REFERENCES user_account(id)
);
CREATE TABLE dispatch_worker_skill (
    worker_id BIGINT UNSIGNED NOT NULL,
    category_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (worker_id, category_id),
    FOREIGN KEY (worker_id) REFERENCES dispatch_worker_profile(worker_id),
    FOREIGN KEY (category_id) REFERENCES category(id)
);
CREATE INDEX idx_dispatch_skill ON dispatch_worker_skill(category_id, worker_id);
CREATE TABLE dispatch_worker_building (
    worker_id BIGINT UNSIGNED NOT NULL,
    building_code VARCHAR(64) NOT NULL,
    PRIMARY KEY (worker_id, building_code),
    FOREIGN KEY (worker_id) REFERENCES dispatch_worker_profile(worker_id),
    FOREIGN KEY (building_code) REFERENCES user_building_option(building_code)
);
CREATE TABLE dispatch_job (
    ticket_id BIGINT UNSIGNED PRIMARY KEY,
    state VARCHAR(24) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    available_at TIMESTAMP(3) NOT NULL,
    reason VARCHAR(32),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id)
);
CREATE INDEX idx_dispatch_job_due ON dispatch_job(state, available_at, ticket_id);
CREATE TABLE dispatch_record (
    ticket_id BIGINT UNSIGNED NOT NULL,
    ticket_version INT NOT NULL,
    worker_id BIGINT UNSIGNED NOT NULL,
    mode VARCHAR(12) NOT NULL,
    actor_id BIGINT UNSIGNED,
    rule_version VARCHAR(16) NOT NULL,
    score DECIMAL(9,5) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    trace_id VARCHAR(64) NOT NULL,
    PRIMARY KEY (ticket_id, ticket_version),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (worker_id) REFERENCES user_account(id),
    FOREIGN KEY (actor_id) REFERENCES user_account(id)
);
CREATE INDEX idx_dispatch_worker_latest ON dispatch_record(worker_id, created_at);
CREATE TABLE dispatch_event (
    event_key VARCHAR(96) NOT NULL,
    receiver_user_id BIGINT UNSIGNED NOT NULL,
    ticket_id BIGINT UNSIGNED NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    state VARCHAR(20) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    available_at TIMESTAMP(3) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (event_key, receiver_user_id),
    FOREIGN KEY (receiver_user_id) REFERENCES user_account(id),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id)
);
CREATE INDEX idx_dispatch_event_due ON dispatch_event(state, available_at);
CREATE TABLE notification (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    receiver_user_id BIGINT UNSIGNED NOT NULL,
    ticket_id BIGINT UNSIGNED NOT NULL,
    event_key VARCHAR(96) NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    read_at TIMESTAMP(3),
    UNIQUE (receiver_user_id, event_key),
    FOREIGN KEY (receiver_user_id) REFERENCES user_account(id),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id)
);
CREATE INDEX idx_dispatch_notification_receipt ON notification(receiver_user_id, read_at, id);
