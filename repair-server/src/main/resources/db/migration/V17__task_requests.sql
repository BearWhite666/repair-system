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
