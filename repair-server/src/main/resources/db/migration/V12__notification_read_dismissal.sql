-- 仅增加个人通知可见性及读序水位，保留原通知、业务工单和 Outbox。
ALTER TABLE notification
    ADD COLUMN read_seq BIGINT UNSIGNED NULL,
    ADD COLUMN deleted_at TIMESTAMP(3) NULL,
    ADD COLUMN deleted_seq BIGINT UNSIGNED NULL;

-- 历史已读采用迁移时本人的当前版本，旧签发快照不会清掉无法证明当时已读的记录。
UPDATE notification n
JOIN notification_feed_state f ON f.receiver_user_id=n.receiver_user_id
SET n.read_seq=f.current_rev
WHERE n.read_at IS NOT NULL;

CREATE INDEX idx_notification_receiver_cleanup ON notification(receiver_user_id,read_seq,created_seq);

-- 隐去事件记录其通知代际，使新补报能够安全重新出现。
ALTER TABLE notification_change ADD COLUMN hidden_created_seq BIGINT UNSIGNED NULL;
