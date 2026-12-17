-- E2E 固定账号；在 Flyway 迁移完成后执行，重复执行会恢复初始状态。
INSERT INTO user_account (username, password_hash, status, must_change_password)
VALUES
    ('reporter1', '$2b$12$8keOwraK1Jbpwoqn7tN3WeoIqcAdII.EPtu4OEpvzVx9ozhjHouA2', 'ACTIVE', 0),
    ('worker1', '$2b$12$8keOwraK1Jbpwoqn7tN3WeoIqcAdII.EPtu4OEpvzVx9ozhjHouA2', 'ACTIVE', 0),
    ('first1', '$2b$12$8keOwraK1Jbpwoqn7tN3WeoIqcAdII.EPtu4OEpvzVx9ozhjHouA2', 'ACTIVE', 1),
    ('admin1', '$2b$12$8keOwraK1Jbpwoqn7tN3WeoIqcAdII.EPtu4OEpvzVx9ozhjHouA2', 'ACTIVE', 0)
ON DUPLICATE KEY UPDATE
    password_hash = VALUES(password_hash),
    status = VALUES(status),
    must_change_password = VALUES(must_change_password),
    token_version = 0,
    failed_login_count = 0,
    locked_until = NULL,
    last_login_at = NULL;

INSERT IGNORE INTO user_role (user_id, role_id)
SELECT u.id, r.id
FROM user_account u
JOIN `role` r ON r.code = 'REPORTER'
WHERE u.username IN ('reporter1', 'first1');

INSERT IGNORE INTO user_role (user_id, role_id)
SELECT u.id, r.id
FROM user_account u
JOIN `role` r ON r.code = 'WORKER'
WHERE u.username = 'worker1';

INSERT IGNORE INTO user_role (user_id, role_id)
SELECT u.id, r.id
FROM user_account u
JOIN `role` r ON r.code = 'ADMIN'
WHERE u.username = 'admin1';

INSERT INTO user_profile (user_id, display_name, employee_no)
SELECT u.id,
       CASE u.username
           WHEN 'reporter1' THEN '报修人'
           WHEN 'worker1' THEN '维修工'
           WHEN 'first1' THEN '首登用户'
           ELSE '管理员'
       END,
       CONCAT('E-', u.username)
FROM user_account u
WHERE u.username IN ('reporter1', 'worker1', 'first1', 'admin1')
ON DUPLICATE KEY UPDATE display_name = VALUES(display_name);