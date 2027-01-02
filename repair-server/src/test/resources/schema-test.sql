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
    actor_user_id BIGINT NULL,
    actor_kind VARCHAR(12) NULL,
    actor_roles VARCHAR(64) NULL,
    reason_code VARCHAR(48) NULL,
    operation_key CHAR(64) NULL UNIQUE,
    action VARCHAR(64) NOT NULL,
    resource_type VARCHAR(32) NOT NULL,
    resource_id BIGINT NULL,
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
CREATE INDEX idx_audit_created_id ON audit_log(created_at,id);
CREATE INDEX idx_audit_action_created_id ON audit_log(action,created_at,id);

CREATE TABLE diagnostic_error (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(18) NULL UNIQUE,
    trace_id CHAR(32) NOT NULL,
    source_kind VARCHAR(8) NOT NULL CHECK (source_kind IN ('CLIENT','SERVER')),
    error_kind VARCHAR(32) NOT NULL,
    route_code VARCHAR(32) NOT NULL,
    occurred_at TIMESTAMP(3) NOT NULL,
    expires_at TIMESTAMP(3) NOT NULL
);
CREATE INDEX idx_diagnostic_trace_time ON diagnostic_error(trace_id,occurred_at,id);
CREATE INDEX idx_diagnostic_expiry ON diagnostic_error(expires_at,id);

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
    repair_completed_at DATETIME(3),
    confirmation_due_at DATETIME(3),
    confirmation_method VARCHAR(8),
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
CREATE INDEX idx_ticket_confirmation_due ON ticket(status, confirmation_due_at, id);

CREATE TABLE ticket_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT NOT NULL,
    actor_id BIGINT NULL,
    action VARCHAR(32) NOT NULL,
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

ALTER TABLE ticket_log ADD CONSTRAINT ck_ticket_log_actor CHECK (
    (actor_role = 'SYSTEM' AND actor_id IS NULL) OR (actor_role <> 'SYSTEM' AND actor_id IS NOT NULL)
);
CREATE INDEX idx_ticket_dispatch_queue ON ticket(status, priority, created_at, id);
CREATE INDEX idx_ticket_worker_load ON ticket(assignee_id, status);

CREATE TABLE dispatch_worker_profile (
    worker_id BIGINT PRIMARY KEY,
    on_duty BOOLEAN NOT NULL DEFAULT FALSE,
    duty_changed_at TIMESTAMP(3),
    max_load INT NOT NULL DEFAULT 5 CHECK (max_load BETWEEN 1 AND 100),
    version INT NOT NULL DEFAULT 0,
    historical_rating DECIMAL(3,2) CHECK (historical_rating BETWEEN 1 AND 5),
    FOREIGN KEY (worker_id) REFERENCES user_account(id)
);
CREATE TABLE dispatch_worker_skill (
    worker_id BIGINT NOT NULL,
    category_id BIGINT NOT NULL,
    PRIMARY KEY (worker_id, category_id),
    FOREIGN KEY (worker_id) REFERENCES dispatch_worker_profile(worker_id),
    FOREIGN KEY (category_id) REFERENCES category(id)
);
CREATE INDEX idx_dispatch_skill ON dispatch_worker_skill(category_id, worker_id);
CREATE TABLE dispatch_worker_building (
    worker_id BIGINT NOT NULL,
    building_code VARCHAR(64) NOT NULL,
    PRIMARY KEY (worker_id, building_code),
    FOREIGN KEY (worker_id) REFERENCES dispatch_worker_profile(worker_id),
    FOREIGN KEY (building_code) REFERENCES user_building_option(building_code)
);
CREATE TABLE dispatch_job (
    ticket_id BIGINT PRIMARY KEY,
    state VARCHAR(24) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    available_at TIMESTAMP(3) NOT NULL,
    reason VARCHAR(32),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id)
);
CREATE INDEX idx_dispatch_job_due ON dispatch_job(state, available_at, ticket_id);
CREATE TABLE dispatch_record (
    ticket_id BIGINT NOT NULL,
    ticket_version INT NOT NULL,
    worker_id BIGINT NOT NULL,
    mode VARCHAR(12) NOT NULL,
    actor_id BIGINT,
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
    receiver_user_id BIGINT NOT NULL,
    ticket_id BIGINT NOT NULL,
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
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    receiver_user_id BIGINT NOT NULL,
    ticket_id BIGINT NOT NULL,
    event_key VARCHAR(96) NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    read_at TIMESTAMP(3),
    UNIQUE (receiver_user_id, event_key),
    FOREIGN KEY (receiver_user_id) REFERENCES user_account(id),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id)
);
CREATE INDEX idx_dispatch_notification_receipt ON notification(receiver_user_id, read_at, id);

ALTER TABLE dispatch_job ADD COLUMN hazard_priority INT NOT NULL DEFAULT 0;

CREATE TABLE emergency_case (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT NOT NULL,
    reporter BIGINT NOT NULL,
    active_key VARCHAR(64),
    active_ticket BIGINT UNIQUE,
    phase VARCHAR(20) NOT NULL,
    summary VARCHAR(500) NOT NULL,
    primary_id BIGINT NOT NULL,
    backup_id BIGINT NOT NULL,
    supervisor BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    claimed_by BIGINT,
    escalation INT NOT NULL DEFAULT 0,
    deadline TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    UNIQUE(reporter,active_key)
);
CREATE INDEX idx_emergency_due ON emergency_case(phase,deadline,id);
CREATE INDEX idx_emergency_rate ON emergency_case(reporter,created_at);

CREATE TABLE emergency_report (
    reporter BIGINT NOT NULL,
    request_key VARCHAR(64) NOT NULL,
    case_id BIGINT NOT NULL,
    fingerprint VARCHAR(64) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY(reporter,request_key)
);
CREATE INDEX idx_emergency_reports ON emergency_report(case_id,created_at);

CREATE TABLE emergency_report_attachment (
    reporter BIGINT NOT NULL,
    request_key VARCHAR(64) NOT NULL,
    attachment_id BIGINT NOT NULL,
    photo_position INT NOT NULL CHECK (photo_position BETWEEN 0 AND 2),
    PRIMARY KEY (reporter, request_key, photo_position),
    UNIQUE (attachment_id),
    FOREIGN KEY (reporter, request_key) REFERENCES emergency_report(reporter, request_key),
    FOREIGN KEY (attachment_id) REFERENCES file_attachment(id)
);

CREATE TABLE emergency_log (
    case_id BIGINT NOT NULL,
    version INT NOT NULL,
    actor BIGINT,
    previous_phase VARCHAR(20),
    phase VARCHAR(20) NOT NULL,
    action VARCHAR(30) NOT NULL,
    reason VARCHAR(300) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY(case_id,version)
);

CREATE TABLE emergency_sim_inbox (
    case_id BIGINT NOT NULL,
    version INT NOT NULL,
    recipient BIGINT NOT NULL,
    kind VARCHAR(30) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY(case_id,version,recipient,kind)
);

CREATE TABLE emergency_duty_guard (
    id INT PRIMARY KEY CHECK (id = 1)
);
INSERT INTO emergency_duty_guard(id) VALUES (1);

CREATE TABLE emergency_duty_shift (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    days_mask INT NOT NULL CHECK (days_mask BETWEEN 1 AND 127),
    start_minute INT NOT NULL CHECK (start_minute BETWEEN 0 AND 1439),
    end_minute INT NOT NULL CHECK (end_minute BETWEEN 0 AND 1439),
    primary_id BIGINT NOT NULL,
    backup_id BIGINT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version INT NOT NULL DEFAULT 0,
    updated_by BIGINT NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    CHECK (primary_id <> backup_id),
    CHECK (start_minute <> end_minute)
);
CREATE INDEX idx_emergency_shift_enabled ON emergency_duty_shift(enabled,id);

ALTER TABLE emergency_case ALTER COLUMN primary_id SET NULL;
ALTER TABLE emergency_case ALTER COLUMN backup_id SET NULL;
ALTER TABLE emergency_case ALTER COLUMN supervisor SET NULL;
ALTER TABLE emergency_case ALTER COLUMN owner_id SET NULL;
ALTER TABLE emergency_case ADD COLUMN workflow_mode VARCHAR(12) NOT NULL DEFAULT 'SIMULATION';
ALTER TABLE emergency_case ADD COLUMN duty_state VARCHAR(20) NOT NULL DEFAULT 'LEGACY';
ALTER TABLE emergency_case ADD COLUMN shift_id BIGINT NULL;
ALTER TABLE emergency_case ADD COLUMN shift_version INT NULL;
ALTER TABLE emergency_case ADD COLUMN shift_start TIMESTAMP(3) NULL;
ALTER TABLE emergency_case ADD COLUMN routing_generation INT NOT NULL DEFAULT 0;
ALTER TABLE emergency_case ADD COLUMN route_claim_token VARCHAR(64) NULL;
ALTER TABLE emergency_case ADD COLUMN route_lease_until TIMESTAMP(3) NULL;
ALTER TABLE emergency_case ADD COLUMN reminder_at TIMESTAMP(3) NULL;
ALTER TABLE emergency_case ADD COLUMN reminder_number INT NOT NULL DEFAULT 0;
CREATE INDEX idx_emergency_production_due ON emergency_case(workflow_mode,phase,deadline,id);
CREATE INDEX idx_emergency_production_reminder ON emergency_case(workflow_mode,duty_state,reminder_at,id);

ALTER TABLE dispatch_event ADD COLUMN emergency_case_id BIGINT NULL;
ALTER TABLE notification ADD COLUMN emergency_case_id BIGINT NULL;

-- V11 通知前端快照、版本与可靠落箱的 H2 隔离测试等价结构。
ALTER TABLE dispatch_event ADD COLUMN lease_owner VARCHAR(96);
ALTER TABLE dispatch_event ADD COLUMN lease_token VARCHAR(36);
ALTER TABLE dispatch_event ADD COLUMN lease_until TIMESTAMP(3);
ALTER TABLE dispatch_event ADD COLUMN published_at TIMESTAMP(3);
ALTER TABLE dispatch_event ADD COLUMN failure_code VARCHAR(48);
ALTER TABLE dispatch_event ADD COLUMN schema_version SMALLINT NOT NULL DEFAULT 1;
CREATE INDEX idx_dispatch_event_lease ON dispatch_event(state,lease_until);
CREATE INDEX idx_dispatch_event_published ON dispatch_event(state,published_at);
ALTER TABLE notification ADD COLUMN created_seq BIGINT NOT NULL;
CREATE UNIQUE INDEX uq_notification_receiver_seq ON notification(receiver_user_id,created_seq);
CREATE TABLE notification_feed_state (
    receiver_user_id BIGINT PRIMARY KEY,
    current_rev BIGINT NOT NULL DEFAULT 0,
    FOREIGN KEY (receiver_user_id) REFERENCES user_account(id) ON DELETE CASCADE
);
CREATE TABLE notification_change (
    receiver_user_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,
    notice_id BIGINT,
    read_through_seq BIGINT,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (receiver_user_id,revision),
    FOREIGN KEY (receiver_user_id) REFERENCES notification_feed_state(receiver_user_id) ON DELETE CASCADE
);
CREATE INDEX idx_notification_change_created ON notification_change(created_at);

-- V12 个人已读通知隐去及代际保护的 H2 等价结构。
ALTER TABLE notification ADD COLUMN read_seq BIGINT;
ALTER TABLE notification ADD COLUMN deleted_at TIMESTAMP(3);
ALTER TABLE notification ADD COLUMN deleted_seq BIGINT;
CREATE INDEX idx_notification_receiver_cleanup ON notification(receiver_user_id,read_seq,created_seq);
ALTER TABLE notification_change ADD COLUMN hidden_created_seq BIGINT;

-- 仅新增工单通信及每人会话游标，既有通知、工单、附件不回填假数据。
CREATE TABLE ticket_chat_message (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    sender_role VARCHAR(16) NOT NULL,
    client_message_id VARCHAR(64) NOT NULL,
    body VARCHAR(500),
    attachment_id BIGINT,
    created_at TIMESTAMP(3) NOT NULL,
    UNIQUE (ticket_id,sender_id,client_message_id),
    UNIQUE (attachment_id),
    CHECK (body IS NOT NULL OR attachment_id IS NOT NULL),
    CHECK (sender_role IN ('REPORTER','WORKER'))
);
CREATE INDEX idx_chat_ticket_message ON ticket_chat_message(ticket_id,id);

CREATE TABLE ticket_chat_read (
    ticket_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    last_read_id BIGINT NOT NULL,
    PRIMARY KEY (ticket_id,user_id)
);

-- 每轮维修完成的可选说明与现场照片，只引用真实的完成日志。
ALTER TABLE ticket_log ADD COLUMN repair_note VARCHAR(500) NULL;
ALTER TABLE file_attachment ADD COLUMN repair_log_id BIGINT NULL;
ALTER TABLE file_attachment ADD COLUMN repair_version INT NULL;
CREATE INDEX idx_file_repair_log ON file_attachment(repair_log_id);

ALTER TABLE user_profile ADD COLUMN email VARCHAR(254) NULL;

CREATE TABLE profile_avatar (
    user_id BIGINT PRIMARY KEY,
    mime VARCHAR(16) NOT NULL,
    content MEDIUMBLOB NOT NULL,
    CONSTRAINT fk_profile_avatar_profile FOREIGN KEY (user_id) REFERENCES user_profile(user_id) ON DELETE CASCADE,
    CONSTRAINT ck_profile_avatar_mime CHECK (mime IN ('image/jpeg','image/png'))
);

-- 调度申请与工单状态独立；多条历史可共存，但一个工单最多一条待审批。
CREATE TABLE task_request (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT UNSIGNED NOT NULL,
    requester_id BIGINT UNSIGNED NOT NULL,
    target_id BIGINT UNSIGNED NOT NULL,
    ticket_version INT NOT NULL,
    request_type VARCHAR(16) NOT NULL,
    status VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    decision_reason VARCHAR(500),
    decided_by BIGINT UNSIGNED,
    decided_at DATETIME(3),
    created_at DATETIME(3) NOT NULL,
    pending_ticket_id BIGINT UNSIGNED GENERATED ALWAYS AS
        (CASE WHEN status='PENDING_APPROVAL' THEN ticket_id ELSE NULL END),
    CONSTRAINT uq_task_request_pending UNIQUE (pending_ticket_id),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (requester_id) REFERENCES user_account(id),
    FOREIGN KEY (target_id) REFERENCES user_account(id),
    FOREIGN KEY (decided_by) REFERENCES user_account(id)
);
CREATE INDEX idx_task_request_queue ON task_request(status,created_at,id);
CREATE INDEX idx_task_request_ticket ON task_request(ticket_id,requester_id,id);

-- 只新增评分及内部回访；不修补或推断既有工单历史。
CREATE TABLE ticket_review (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT NOT NULL,
    reporter_id BIGINT NOT NULL,
    repair_worker_id BIGINT NOT NULL,
    repair_log_id BIGINT NOT NULL,
    score TINYINT NOT NULL,
    comment VARCHAR(500),
    created_at DATETIME(3) NOT NULL,
    CONSTRAINT uq_ticket_review_ticket UNIQUE (ticket_id),
    CONSTRAINT ck_ticket_review_score CHECK (score BETWEEN 1 AND 5),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (reporter_id) REFERENCES user_account(id),
    FOREIGN KEY (repair_worker_id) REFERENCES user_account(id),
    FOREIGN KEY (repair_log_id) REFERENCES ticket_log(id)
);

CREATE INDEX idx_ticket_review_worker_time ON ticket_review(repair_worker_id,created_at);
CREATE INDEX idx_ticket_review_time_score ON ticket_review(created_at,score);

CREATE TABLE review_followup (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    review_id BIGINT NOT NULL,
    status VARCHAR(8) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    handled_by BIGINT,
    handled_at DATETIME(3),
    result VARCHAR(1000),
    CONSTRAINT uq_review_followup_review UNIQUE (review_id),
    CONSTRAINT ck_review_followup_handling CHECK (
        (status='OPEN' AND handled_by IS NULL AND handled_at IS NULL AND result IS NULL)
        OR (status='CLOSED' AND handled_by IS NOT NULL AND handled_at IS NOT NULL AND result IS NOT NULL)
    ),
    FOREIGN KEY (review_id) REFERENCES ticket_review(id),
    FOREIGN KEY (handled_by) REFERENCES user_account(id)
);

CREATE INDEX idx_review_followup_status_time ON review_followup(status,created_at,id);

CREATE TABLE ticket_sla_policy (
    id TINYINT PRIMARY KEY,
    auto_reassign BOOLEAN NOT NULL DEFAULT FALSE,
    effective_from TIMESTAMP(3) NULL,
    version INT NOT NULL DEFAULT 0,
    CONSTRAINT chk_sla_policy_singleton CHECK (id = 1),
    CONSTRAINT chk_sla_policy_effective CHECK (
        (auto_reassign = TRUE AND effective_from IS NOT NULL) OR
        (auto_reassign = FALSE AND effective_from IS NULL)
    )
);
INSERT INTO ticket_sla_policy(id) VALUES (1);

CREATE TABLE ticket_sla_escalation (
    ticket_id BIGINT PRIMARY KEY,
    deadline DATETIME(3) NOT NULL,
    detected_at TIMESTAMP(3) NOT NULL,
    observed_status VARCHAR(24) NOT NULL,
    observed_owner_id BIGINT NULL,
    observed_version INT NOT NULL,
    policy_version INT NOT NULL,
    decision VARCHAR(16) NOT NULL,
    reason_code VARCHAR(32) NULL,
    target_id BIGINT NULL,
    decided_at TIMESTAMP(3) NULL,
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (observed_owner_id) REFERENCES user_account(id),
    FOREIGN KEY (target_id) REFERENCES user_account(id)
);
CREATE INDEX idx_sla_pending ON ticket_sla_escalation(decision, ticket_id);
CREATE INDEX idx_ticket_sla_due ON ticket(overdue, sla_deadline, id, status);

-- V20：独立测试库的库存余额与不可变流水。
CREATE TABLE inventory_item (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sku_code VARCHAR(64) NOT NULL,
    name VARCHAR(100) NOT NULL,
    spec VARCHAR(120) NOT NULL,
    unit VARCHAR(16) NOT NULL,
    on_hand INT NOT NULL DEFAULT 0,
    low_threshold INT NOT NULL DEFAULT 0,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    metadata_version INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    CONSTRAINT uk_inventory_sku UNIQUE (sku_code),
    CONSTRAINT chk_inventory_qty CHECK (on_hand BETWEEN 0 AND 1000000000 AND low_threshold BETWEEN 0 AND 1000000000)
);
CREATE INDEX idx_inventory_enabled_name ON inventory_item(enabled, name, id);

CREATE TABLE inventory_movement (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT NOT NULL,
    direction VARCHAR(3) NOT NULL,
    reason_type VARCHAR(20) NOT NULL,
    positive_qty INT NOT NULL,
    before_qty INT NOT NULL,
    after_qty INT NOT NULL,
    actor_id BIGINT NOT NULL,
    happened_at TIMESTAMP(3) NOT NULL,
    reason VARCHAR(300),
    ticket_id BIGINT,
    completion_log_id BIGINT,
    completion_version INT,
    sku_snapshot VARCHAR(64) NOT NULL,
    name_snapshot VARCHAR(100) NOT NULL,
    spec_snapshot VARCHAR(120) NOT NULL,
    unit_snapshot VARCHAR(16) NOT NULL,
    manual_command_key VARCHAR(64),
    original_movement_id BIGINT,
    CONSTRAINT fk_inventory_movement_item FOREIGN KEY (item_id) REFERENCES inventory_item(id),
    CONSTRAINT fk_inventory_movement_actor FOREIGN KEY (actor_id) REFERENCES user_account(id),
    CONSTRAINT fk_inventory_movement_ticket FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    CONSTRAINT fk_inventory_movement_log FOREIGN KEY (completion_log_id) REFERENCES ticket_log(id),
    CONSTRAINT fk_inventory_movement_origin FOREIGN KEY (original_movement_id) REFERENCES inventory_movement(id),
    CONSTRAINT uk_inventory_completion UNIQUE (completion_log_id, item_id),
    CONSTRAINT uk_inventory_manual_command UNIQUE (actor_id, manual_command_key),
    CONSTRAINT chk_inventory_movement_qty CHECK (
        positive_qty BETWEEN 1 AND 1000000000 AND before_qty BETWEEN 0 AND 1000000000 AND after_qty BETWEEN 0 AND 1000000000
        AND ((direction='IN' AND after_qty=before_qty+positive_qty) OR (direction='OUT' AND after_qty=before_qty-positive_qty))
    ),
    CONSTRAINT chk_inventory_movement_scope CHECK (
        (reason_type='COMPLETION_USE' AND direction='OUT' AND ticket_id IS NOT NULL AND completion_log_id IS NOT NULL
            AND completion_version IS NOT NULL AND manual_command_key IS NULL AND original_movement_id IS NULL)
        OR (reason_type IN ('RECEIPT','MANUAL_OUT','ADJUST_IN','ADJUST_OUT','RETURN') AND ticket_id IS NULL
            AND completion_log_id IS NULL AND completion_version IS NULL AND manual_command_key IS NOT NULL
            AND ((reason_type='RETURN' AND original_movement_id IS NOT NULL)
                OR (reason_type<>'RETURN' AND original_movement_id IS NULL)))
    )
);
CREATE INDEX idx_inventory_movement_item_time ON inventory_movement(item_id, happened_at, id);
CREATE INDEX idx_inventory_movement_time ON inventory_movement(happened_at, id);
CREATE INDEX idx_inventory_movement_ticket ON inventory_movement(ticket_id, completion_log_id);
CREATE INDEX idx_inventory_movement_origin ON inventory_movement(original_movement_id);

-- Knowledge base: immutable versions, index outbox and redacted feedback.
CREATE TABLE kb_entry (
    id BIGINT NOT NULL AUTO_INCREMENT,
    kind VARCHAR(8) NOT NULL,
    lifecycle VARCHAR(12) NOT NULL,
    revision INT NOT NULL,
    latest_version INT NOT NULL,
    active_version INT NULL,
    draft_version INT NULL,
    projection_revision INT NULL,
    draft_category_id BIGINT NULL,
    draft_normalized_name VARCHAR(100) NULL,
    primary_category_id BIGINT NOT NULL,
    normalized_name VARCHAR(100) NULL,
    sort_order INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_kb_entry_name UNIQUE (kind, primary_category_id, normalized_name),
    CONSTRAINT uk_kb_entry_draft_name UNIQUE (kind, draft_category_id, draft_normalized_name),
    CONSTRAINT fk_kb_entry_draft_category FOREIGN KEY (draft_category_id) REFERENCES category (id),
    CONSTRAINT fk_kb_entry_category FOREIGN KEY (primary_category_id) REFERENCES category (id),
    CONSTRAINT chk_kb_entry_kind CHECK (kind IN ('FAQ', 'ACTION')),
    CONSTRAINT chk_kb_entry_lifecycle CHECK (lifecycle IN ('DRAFT', 'PUBLISHED', 'DISABLED', 'DELETED')),
    CONSTRAINT chk_kb_entry_active CHECK ((lifecycle = 'PUBLISHED') = (active_version IS NOT NULL)),
    CONSTRAINT chk_kb_entry_name CHECK ((lifecycle = 'DELETED') = (normalized_name IS NULL)),
    CONSTRAINT chk_kb_entry_draft CHECK (lifecycle <> 'DRAFT' OR draft_version IS NOT NULL)
);

CREATE TABLE kb_entry_version (
    entry_id BIGINT NOT NULL,
    version INT NOT NULL,
    title VARCHAR(100) NOT NULL,
    normalized_title VARCHAR(100) NOT NULL,
    primary_category_id BIGINT NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    source_reference VARCHAR(255) NOT NULL,
    verification_note VARCHAR(500) NOT NULL,
    action_template VARCHAR(32) NULL,
    action_risk VARCHAR(16) NULL,
    tools_used VARCHAR(500) NOT NULL DEFAULT '',
    user_doable TINYINT NOT NULL DEFAULT 0,
    approved TINYINT NOT NULL DEFAULT 0,
    author_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    published_at DATETIME(3) NULL,
    answer_text TEXT NULL,
    PRIMARY KEY (entry_id, version),
    CONSTRAINT fk_kb_version_entry FOREIGN KEY (entry_id) REFERENCES kb_entry (id),
    CONSTRAINT fk_kb_version_category FOREIGN KEY (primary_category_id) REFERENCES category (id),
    CONSTRAINT fk_kb_version_author FOREIGN KEY (author_id) REFERENCES user_account (id)
);

CREATE TABLE kb_version_category (
    entry_id BIGINT NOT NULL,
    version INT NOT NULL,
    category_id BIGINT NOT NULL,
    PRIMARY KEY (entry_id, version, category_id),
    CONSTRAINT fk_kb_scope_version FOREIGN KEY (entry_id, version) REFERENCES kb_entry_version (entry_id, version),
    CONSTRAINT fk_kb_scope_category FOREIGN KEY (category_id) REFERENCES category (id)
);

CREATE TABLE kb_version_action (
    entry_id BIGINT NOT NULL,
    version INT NOT NULL,
    step_order INT NOT NULL,
    action_id BIGINT NULL,
    action_version INT NULL,
    inline_template VARCHAR(32) NULL,
    PRIMARY KEY (entry_id, version, step_order),
    CONSTRAINT uk_kb_version_action UNIQUE (entry_id, version, action_id),
    CONSTRAINT fk_kb_ref_faq FOREIGN KEY (entry_id, version) REFERENCES kb_entry_version (entry_id, version),
    CONSTRAINT fk_kb_ref_action FOREIGN KEY (action_id, action_version) REFERENCES kb_entry_version (entry_id, version),
    CONSTRAINT chk_kb_step_kind CHECK (
        (inline_template IS NULL AND action_id IS NOT NULL AND action_version IS NOT NULL)
        OR (inline_template IS NOT NULL AND inline_template IN ('OBSERVE_LOCATION', 'OBSERVE_VISIBLE_STATUS', 'READ_VISIBLE_LABEL')
            AND action_id IS NULL AND action_version IS NULL)
    )
);

CREATE TABLE kb_version_term (
    entry_id BIGINT NOT NULL,
    version INT NOT NULL,
    normalized_term VARCHAR(100) NOT NULL,
    PRIMARY KEY (entry_id, version, normalized_term),
    CONSTRAINT fk_kb_term_version FOREIGN KEY (entry_id, version) REFERENCES kb_entry_version (entry_id, version)
);

CREATE TABLE kb_index_job (
    id BIGINT NOT NULL AUTO_INCREMENT,
    entry_id BIGINT NOT NULL,
    target_revision INT NOT NULL,
    operation VARCHAR(12) NOT NULL,
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    trace_id VARCHAR(32) NOT NULL,
    next_attempt_at DATETIME(3) NOT NULL,
    lease_token VARCHAR(36) NULL,
    lease_until DATETIME(3) NULL,
    error_code VARCHAR(32) NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_kb_job_revision UNIQUE (entry_id, target_revision),
    CONSTRAINT fk_kb_job_entry FOREIGN KEY (entry_id) REFERENCES kb_entry (id),
    CONSTRAINT chk_kb_job_status CHECK (status IN ('PENDING', 'SYNCED', 'FAILED')),
    CONSTRAINT chk_kb_job_operation CHECK (operation IN ('UPSERT', 'REMOVE'))
);

CREATE TABLE kb_search_term (
    entry_id BIGINT NOT NULL,
    target_revision INT NOT NULL,
    normalized_term VARCHAR(100) NOT NULL,
    PRIMARY KEY (entry_id, target_revision, normalized_term),
    CONSTRAINT fk_kb_projection_entry FOREIGN KEY (entry_id) REFERENCES kb_entry (id)
);

CREATE TABLE kb_feedback_event (
    id BIGINT NOT NULL AUTO_INCREMENT,
    subject_key CHAR(64) NOT NULL,
    event_key VARCHAR(64) NOT NULL,
    context_key CHAR(64) NOT NULL,
    event_type VARCHAR(12) NOT NULL,
    faq_id BIGINT NULL,
    faq_version INT NULL,
    category_id BIGINT NULL,
    topic_code VARCHAR(20) NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_kb_feedback_event UNIQUE (subject_key, event_key),
    CONSTRAINT uk_kb_feedback_context UNIQUE (subject_key, context_key, event_type),
    CONSTRAINT fk_kb_feedback_version FOREIGN KEY (faq_id, faq_version) REFERENCES kb_entry_version (entry_id, version),
    CONSTRAINT fk_kb_feedback_category FOREIGN KEY (category_id) REFERENCES category (id),
    CONSTRAINT chk_kb_feedback_type CHECK (event_type IN ('VIEW', 'UNRESOLVED', 'MISS')),
    CONSTRAINT chk_kb_feedback_scope CHECK (
        (event_type = 'MISS' AND faq_id IS NULL AND faq_version IS NULL AND topic_code IS NOT NULL)
        OR (event_type <> 'MISS' AND faq_id IS NOT NULL AND faq_version IS NOT NULL AND topic_code IS NULL)
    )
);
