-- 只新增评分及内部回访；不修补或推断既有工单历史。
CREATE TABLE ticket_review (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT UNSIGNED NOT NULL,
    reporter_id BIGINT UNSIGNED NOT NULL,
    repair_worker_id BIGINT UNSIGNED NOT NULL,
    repair_log_id BIGINT UNSIGNED NOT NULL,
    score TINYINT UNSIGNED NOT NULL,
    comment VARCHAR(500),
    created_at DATETIME(3) NOT NULL,
    CONSTRAINT uq_ticket_review_ticket UNIQUE (ticket_id),
    CONSTRAINT ck_ticket_review_score CHECK (score BETWEEN 1 AND 5),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (reporter_id) REFERENCES user_account(id),
    FOREIGN KEY (repair_worker_id) REFERENCES user_account(id),
    FOREIGN KEY (repair_log_id) REFERENCES ticket_log(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE INDEX idx_ticket_review_worker_time ON ticket_review(repair_worker_id,created_at);
CREATE INDEX idx_ticket_review_time_score ON ticket_review(created_at,score);

CREATE TABLE review_followup (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    review_id BIGINT UNSIGNED NOT NULL,
    status VARCHAR(8) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    handled_by BIGINT UNSIGNED,
    handled_at DATETIME(3),
    result VARCHAR(1000),
    CONSTRAINT uq_review_followup_review UNIQUE (review_id),
    CONSTRAINT ck_review_followup_handling CHECK (
        (status='OPEN' AND handled_by IS NULL AND handled_at IS NULL AND result IS NULL)
        OR (status='CLOSED' AND handled_by IS NOT NULL AND handled_at IS NOT NULL AND result IS NOT NULL)
    ),
    FOREIGN KEY (review_id) REFERENCES ticket_review(id),
    FOREIGN KEY (handled_by) REFERENCES user_account(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE INDEX idx_review_followup_status_time ON review_followup(status,created_at,id);
