-- E2E 固定账号；在 Flyway 迁移完成后执行，重复执行会恢复初始状态。
START TRANSACTION;

CREATE TEMPORARY TABLE e2e_account_fixture (
    username VARCHAR(64) PRIMARY KEY,
    must_change_password BOOLEAN NOT NULL
);
INSERT INTO e2e_account_fixture VALUES
    ('reporter1', 0), ('worker1', 0), ('first1', 1), ('admin1', 0);

-- Fixture aliases are reserved in this disposable E2E database.
-- username is no longer a unique key after V2.
SET @e2e_password_hash = '$2b$12$8keOwraK1Jbpwoqn7tN3WeoIqcAdII.EPtu4OEpvzVx9ozhjHouA2';
INSERT INTO user_account (username, password_hash, status, must_change_password)
SELECT f.username, @e2e_password_hash, 'ACTIVE', f.must_change_password
FROM e2e_account_fixture f
WHERE NOT EXISTS (SELECT 1 FROM user_account u WHERE u.username = f.username);

UPDATE user_account u JOIN e2e_account_fixture f ON u.username = f.username
SET u.password_hash = @e2e_password_hash, u.status = 'ACTIVE',
    u.must_change_password = f.must_change_password, u.token_version = 0,
    u.failed_login_count = 0, u.locked_until = NULL, u.last_login_at = NULL;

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
       CASE u.username WHEN 'reporter1' THEN '2026031700001' WHEN 'worker1' THEN '2026031700002' WHEN 'first1' THEN '2026031700003' ELSE '2026031700004' END
FROM user_account u
WHERE u.username IN ('reporter1', 'worker1', 'first1', 'admin1')
ON DUPLICATE KEY UPDATE display_name = VALUES(display_name);

DROP TEMPORARY TABLE e2e_account_fixture;
COMMIT;
