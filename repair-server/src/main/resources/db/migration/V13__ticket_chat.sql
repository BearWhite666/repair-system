-- 仅新增工单通信及每人会话游标，既有通知、工单、附件不回填假数据。
CREATE TABLE ticket_chat_message (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    ticket_id BIGINT UNSIGNED NOT NULL,
    sender_id BIGINT UNSIGNED NOT NULL,
    sender_role VARCHAR(16) NOT NULL,
    client_message_id VARCHAR(64) NOT NULL,
    body VARCHAR(500),
    attachment_id BIGINT UNSIGNED,
    created_at TIMESTAMP(3) NOT NULL,
    UNIQUE (ticket_id,sender_id,client_message_id),
    UNIQUE (attachment_id),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (sender_id) REFERENCES user_account(id),
    FOREIGN KEY (attachment_id) REFERENCES file_attachment(id),
    CHECK (body IS NOT NULL OR attachment_id IS NOT NULL),
    CHECK (sender_role IN ('REPORTER','WORKER'))
);
CREATE INDEX idx_chat_ticket_message ON ticket_chat_message(ticket_id,id);

CREATE TABLE ticket_chat_read (
    ticket_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    last_read_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (ticket_id,user_id),
    FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    FOREIGN KEY (user_id) REFERENCES user_account(id)
);
