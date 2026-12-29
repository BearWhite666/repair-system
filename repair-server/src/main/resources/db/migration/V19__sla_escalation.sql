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
    ticket_id BIGINT UNSIGNED PRIMARY KEY,
    deadline DATETIME(3) NOT NULL,
    detected_at TIMESTAMP(3) NOT NULL,
    observed_status VARCHAR(24) NOT NULL,
    observed_owner_id BIGINT UNSIGNED NULL,
    observed_version INT NOT NULL,
    policy_version INT NOT NULL,
    decision VARCHAR(16) NOT NULL,
    reason_code VARCHAR(32) NULL,
    target_id BIGINT UNSIGNED NULL,
    decided_at TIMESTAMP(3) NULL,
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (observed_owner_id) REFERENCES user_account(id),
    FOREIGN KEY (target_id) REFERENCES user_account(id)
);
CREATE INDEX idx_sla_pending ON ticket_sla_escalation(decision, ticket_id);
CREATE INDEX idx_ticket_sla_due ON ticket(overdue, sla_deadline, id, status);
