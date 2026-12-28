-- 仅在 Flyway 已迁移的一次性系统测试数据库导入一次。
START TRANSACTION;
SET @password_hash = '$2b$12$8keOwraK1Jbpwoqn7tN3WeoIqcAdII.EPtu4OEpvzVx9ozhjHouA2';

INSERT INTO user_account (id, username, password_hash, status, must_change_password) VALUES
    (9101, 'system-reporter', @password_hash, 'ACTIVE', 0),
    (9102, 'system-worker', @password_hash, 'ACTIVE', 0),
    (9103, 'system-first', @password_hash, 'ACTIVE', 1),
    (9104, 'system-admin', @password_hash, 'ACTIVE', 0),
    (9105, 'system-backup', @password_hash, 'ACTIVE', 0);

INSERT INTO user_role (user_id, role_id)
SELECT account.id, team_role.id
FROM user_account account JOIN `role` team_role
ON team_role.code = CASE account.id
    WHEN 9101 THEN 'REPORTER' WHEN 9102 THEN 'WORKER' WHEN 9103 THEN 'REPORTER'
    WHEN 9104 THEN 'ADMIN' WHEN 9105 THEN 'WORKER' END
WHERE account.id BETWEEN 9101 AND 9105;

INSERT INTO user_profile (user_id, display_name, employee_no) VALUES
    (9101, '系统报修人', '2026031700011'),
    (9102, '系统主岗维修工', '2026031700012'),
    (9103, '系统首登用户', '2026031700013'),
    (9104, '系统管理员', '2026031700014'),
    (9105, '系统备岗维修工', '2026031700015');

INSERT INTO user_building_option (building_code, campus_name, building_name)
VALUES ('SYSTEM-E2E', '合成校区', '系统测试楼');

SET @lighting = (SELECT id FROM category WHERE name = '照明');
SET @water = (SELECT id FROM category WHERE name = '水电');
INSERT INTO dispatch_worker_profile (worker_id, on_duty, max_load)
VALUES (9102, TRUE, 20), (9105, TRUE, 20);
INSERT INTO dispatch_worker_skill (worker_id, category_id)
VALUES (9102, @lighting), (9102, @water), (9105, @lighting);
INSERT INTO dispatch_worker_building (worker_id, building_code) VALUES (9102, 'SYSTEM-E2E');

-- 周一至周日两段无缝覆盖。排班资格与普通派单技能分别维护。
INSERT INTO emergency_duty_shift (days_mask, start_minute, end_minute, primary_id, backup_id, updated_by, updated_at)
VALUES (127, 0, 720, 9102, 9105, 9104, CURRENT_TIMESTAMP(3)),
       (127, 720, 0, 9102, 9105, 9104, CURRENT_TIMESTAMP(3));

-- 独立的在办起点。后续每次状态变更均通过真实界面。
INSERT INTO ticket (id, ticket_no, reporter_id, category_id, building_code, building, room, title,
    description, priority, status, source, accepted, created_at, sla_deadline, version, assignee_id)
VALUES
    (9207, 'RP20261228-000007', 9101, @water, 'SYSTEM-E2E', '系统测试楼', '207', '系统人工调度工单', '合成水管检修', 'NORMAL', 'ASSIGNED', 'NONE', FALSE, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3) + INTERVAL 2 DAY, 1, 9102),
    (9211, 'RP20261228-000011', 9101, @lighting, 'SYSTEM-E2E', '系统测试楼', '211', '系统双向会话工单', '合成照明检修', 'NORMAL', 'ASSIGNED', 'NONE', FALSE, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3) + INTERVAL 2 DAY, 1, 9102),
    (9212, 'RP20261228-000012', 9101, @lighting, 'SYSTEM-E2E', '系统测试楼', '212', '系统实时通知工单', '合成照明检修', 'NORMAL', 'ASSIGNED', 'NONE', FALSE, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3) + INTERVAL 2 DAY, 1, 9102),
    (9213, 'RP20261228-000013', 9101, @water, 'SYSTEM-E2E', '系统测试楼', '213', '系统退回待派工单', '合成水管检修', 'NORMAL', 'ASSIGNED', 'NONE', FALSE, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3) + INTERVAL 2 DAY, 1, 9102),
    (9214, 'RP20261228-000014', 9101, @lighting, 'SYSTEM-E2E', '系统测试楼', '214', '系统转派申请工单', '合成照明检修', 'NORMAL', 'ASSIGNED', 'NONE', FALSE, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3) + INTERVAL 2 DAY, 1, 9102),
    (9215, 'RP20261228-000015', 9101, @lighting, 'SYSTEM-E2E', '系统测试楼', '215', '系统协办申请工单', '合成照明检修', 'NORMAL', 'ASSIGNED', 'NONE', FALSE, CURRENT_TIMESTAMP(3), CURRENT_TIMESTAMP(3) + INTERVAL 2 DAY, 1, 9102);
COMMIT;
