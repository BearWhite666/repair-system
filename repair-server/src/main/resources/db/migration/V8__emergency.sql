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
