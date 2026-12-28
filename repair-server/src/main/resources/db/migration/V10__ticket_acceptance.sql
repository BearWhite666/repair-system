ALTER TABLE ticket ADD COLUMN repair_completed_at DATETIME(3) NULL;
ALTER TABLE ticket ADD COLUMN confirmation_due_at DATETIME(3) NULL;
ALTER TABLE ticket ADD COLUMN confirmation_method VARCHAR(8) NULL;
CREATE INDEX idx_ticket_confirmation_due ON ticket(status, confirmation_due_at, id);

ALTER TABLE ticket_log MODIFY COLUMN actor_id BIGINT UNSIGNED NULL;
ALTER TABLE ticket_log MODIFY COLUMN action VARCHAR(32) NOT NULL;

-- 工单时间采用应用的 UTC 时钟。仅从当前维修轮次的可信状态流转补录维修完成时间。
SET @acceptance_migration_at = UTC_TIMESTAMP(3);

UPDATE ticket t
SET repair_completed_at = (
    SELECT CASE WHEN l.action = 'REPAIR_COMPLETED' AND l.actor_role = 'WORKER' AND l.actor_id = t.assignee_id
        AND l.from_status IN ('ASSIGNED', 'PROCESSING', 'IN_PROGRESS') AND l.to_status = 'PENDING_CONFIRM'
        AND l.created_at BETWEEN t.created_at AND @acceptance_migration_at THEN l.created_at END
    FROM ticket_log l
    WHERE l.ticket_id = t.id AND (l.from_status IS NULL OR l.from_status <> l.to_status)
    ORDER BY l.created_at DESC, l.id DESC
    LIMIT 1
)
WHERE t.status = 'PENDING_CONFIRM';

-- 无可信日志时从本次迁移起给足验收窗口，且不伪造维修完成时间。
UPDATE ticket
SET confirmation_due_at = TIMESTAMPADD(HOUR, 360, COALESCE(repair_completed_at, @acceptance_migration_at))
WHERE status = 'PENDING_CONFIRM';
