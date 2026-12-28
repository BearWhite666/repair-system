-- 只扩展站内通知及现有 Outbox，不重写 V1～V10。
ALTER TABLE dispatch_event
    ADD COLUMN lease_owner VARCHAR(96) NULL,
    ADD COLUMN lease_token VARCHAR(36) NULL,
    ADD COLUMN lease_until TIMESTAMP(3) NULL,
    ADD COLUMN published_at TIMESTAMP(3) NULL,
    ADD COLUMN failure_code VARCHAR(48) NULL,
    ADD COLUMN schema_version SMALLINT NOT NULL DEFAULT 1;
CREATE INDEX idx_dispatch_event_lease ON dispatch_event(state, lease_until);
CREATE INDEX idx_dispatch_event_published ON dispatch_event(state, published_at);

ALTER TABLE notification ADD COLUMN created_seq BIGINT UNSIGNED NULL;

-- 历史通知仅建立稳定顺序，不伪造已读时间或历史实时事件。
UPDATE notification n
JOIN (SELECT id, ROW_NUMBER() OVER (PARTITION BY receiver_user_id ORDER BY id) AS seq
      FROM notification) ranked ON ranked.id=n.id
SET n.created_seq=ranked.seq;

ALTER TABLE notification MODIFY COLUMN created_seq BIGINT UNSIGNED NOT NULL;
CREATE UNIQUE INDEX uq_notification_receiver_seq ON notification(receiver_user_id, created_seq);

CREATE TABLE notification_feed_state (
    receiver_user_id BIGINT UNSIGNED PRIMARY KEY,
    current_rev BIGINT UNSIGNED NOT NULL DEFAULT 0,
    FOREIGN KEY (receiver_user_id) REFERENCES user_account(id) ON DELETE CASCADE
);
INSERT INTO notification_feed_state(receiver_user_id,current_rev)
SELECT receiver_user_id,MAX(created_seq) FROM notification GROUP BY receiver_user_id;

CREATE TABLE notification_change (
    receiver_user_id BIGINT UNSIGNED NOT NULL,
    revision BIGINT UNSIGNED NOT NULL,
    kind VARCHAR(16) NOT NULL,
    notice_id BIGINT UNSIGNED NULL,
    read_through_seq BIGINT UNSIGNED NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (receiver_user_id, revision),
    FOREIGN KEY (receiver_user_id) REFERENCES notification_feed_state(receiver_user_id) ON DELETE CASCADE
);
CREATE INDEX idx_notification_change_created ON notification_change(created_at);
