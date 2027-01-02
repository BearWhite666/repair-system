-- 同一收件人同一险情仅保留最新无人接管通知，其余只软隐藏，原始通知、Outbox、读态与业务日志不删除。
CREATE TEMPORARY TABLE tmp_unclaimed_notice_duplicates AS
SELECT n.id,n.receiver_user_id
FROM notification n
JOIN (
    SELECT receiver_user_id,emergency_case_id,MAX(created_seq) AS latest_seq
    FROM notification
    WHERE event_type='EMERGENCY_UNCLAIMED' AND emergency_case_id IS NOT NULL
    GROUP BY receiver_user_id,emergency_case_id
) latest ON latest.receiver_user_id=n.receiver_user_id AND latest.emergency_case_id=n.emergency_case_id
WHERE n.event_type='EMERGENCY_UNCLAIMED' AND n.created_seq<latest.latest_seq
    AND (n.deleted_seq IS NULL OR n.deleted_seq<n.created_seq);

-- 原缓存通过有意保留的增量水位缺口重建快照，防止前端继续显示旧重复行。
UPDATE notification_feed_state f
JOIN (SELECT DISTINCT receiver_user_id FROM tmp_unclaimed_notice_duplicates) affected
    ON affected.receiver_user_id=f.receiver_user_id
SET f.current_rev=f.current_rev+1;

UPDATE notification n
JOIN tmp_unclaimed_notice_duplicates d ON d.id=n.id
JOIN notification_feed_state f ON f.receiver_user_id=n.receiver_user_id
SET n.deleted_at=UTC_TIMESTAMP(3),n.deleted_seq=f.current_rev;

DROP TEMPORARY TABLE tmp_unclaimed_notice_duplicates;

CREATE INDEX idx_notification_unclaimed_group
    ON notification(receiver_user_id,event_type,emergency_case_id,created_seq);
