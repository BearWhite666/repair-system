ALTER TABLE ticket_log ADD COLUMN remark VARCHAR(500) NULL;
CREATE TABLE ticket_collaborator (
    ticket_id BIGINT UNSIGNED NOT NULL,
    worker_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY(ticket_id, worker_id),
    FOREIGN KEY(ticket_id) REFERENCES ticket(id),
    FOREIGN KEY(worker_id) REFERENCES user_account(id)
);
CREATE INDEX idx_collaborator_worker ON ticket_collaborator(worker_id, ticket_id);
CREATE INDEX idx_ticket_reporter_page ON ticket(reporter_id, created_at DESC, id DESC);
