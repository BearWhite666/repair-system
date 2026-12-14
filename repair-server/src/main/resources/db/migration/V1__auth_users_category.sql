CREATE TABLE user_account (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    username VARCHAR(64) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    must_change_password TINYINT(1) NOT NULL DEFAULT 1,
    token_version INT UNSIGNED NOT NULL DEFAULT 0,
    failed_login_count SMALLINT UNSIGNED NOT NULL DEFAULT 0,
    locked_until DATETIME(3) NULL,
    last_login_at DATETIME(3) NULL,
    version INT UNSIGNED NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_account_username (username),
    KEY idx_user_account_status (status),
    KEY idx_user_account_locked (locked_until)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `role` (
    id SMALLINT UNSIGNED NOT NULL AUTO_INCREMENT,
    code VARCHAR(16) NOT NULL,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE permission (
    id INT UNSIGNED NOT NULL AUTO_INCREMENT,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_permission_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_role (
    user_id BIGINT UNSIGNED NOT NULL,
    role_id SMALLINT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id, role_id),
    KEY idx_user_role_role (role_id),
    CONSTRAINT fk_user_role_user FOREIGN KEY (user_id) REFERENCES user_account (id),
    CONSTRAINT fk_user_role_role FOREIGN KEY (role_id) REFERENCES `role` (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE role_permission (
    role_id SMALLINT UNSIGNED NOT NULL,
    permission_id INT UNSIGNED NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (role_id, permission_id),
    KEY idx_role_permission_permission (permission_id),
    CONSTRAINT fk_role_permission_role FOREIGN KEY (role_id) REFERENCES `role` (id),
    CONSTRAINT fk_role_permission_permission FOREIGN KEY (permission_id) REFERENCES permission (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_profile (
    user_id BIGINT UNSIGNED NOT NULL,
    display_name VARCHAR(64) NOT NULL,
    phone VARCHAR(32) NULL,
    employee_no VARCHAR(64) NOT NULL,
    department VARCHAR(128) NULL,
    building VARCHAR(64) NULL,
    skills JSON NULL,
    max_load SMALLINT UNSIGNED NOT NULL DEFAULT 5,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_user_profile_employee_no (employee_no),
    KEY idx_user_profile_building (building),
    CONSTRAINT fk_user_profile_user FOREIGN KEY (user_id) REFERENCES user_account (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE category (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NULL,
    sort_order INT NOT NULL DEFAULT 0,
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
    version INT UNSIGNED NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_category_name (name),
    KEY idx_category_status_sort (status, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO `role` (code, name, description) VALUES
('REPORTER', '报修人', '全体教职工'),
('WORKER', '维修工', '现场处理人员'),
('ADMIN', '管理员', '调度与后台管理');

INSERT INTO permission (code, name) VALUES
('REPORT_CREATE', '提交报修'),
('FAQ_VIEW', '查看 FAQ'),
('AI_DIAGNOSE', 'AI 诊断'),
('TICKET_VIEW_SELF', '查看本人工单'),
('TICKET_CHAT', '工单沟通'),
('ACCEPTANCE_SUBMIT', '提交验收'),
('NOTIFICATION_VIEW', '查看通知'),
('TASK_VIEW_SELF', '查看本人任务'),
('TASK_COMPLETE', '完成任务'),
('TASK_RETURN', '退回任务'),
('TRANSFER_REQUEST', '申请转派/协办'),
('ON_DUTY_TOGGLE', '在岗切换'),
('INVENTORY_USE', '领用备件'),
('TICKET_VIEW_ASSIGNED', '查看指派工单'),
('TICKET_VIEW_ALL', '查看全部工单'),
('DISPATCH_MANAGE', '派单管理'),
('TRANSFER_APPROVE', '审批转派/协办'),
('SLA_MANAGE', 'SLA 管理'),
('INVENTORY_MANAGE', '库存管理'),
('ASSESSMENT_VIEW', '查看考核'),
('USER_MANAGE', '用户管理'),
('CATEGORY_MANAGE', '分类管理'),
('KB_MANAGE', '知识库管理'),
('AUDIT_VIEW', '审计查看'),
('DASHBOARD_VIEW', '看板查看');

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM `role` r JOIN permission p
WHERE r.code = 'REPORTER'
  AND p.code IN ('REPORT_CREATE','FAQ_VIEW','AI_DIAGNOSE','TICKET_VIEW_SELF','TICKET_CHAT','ACCEPTANCE_SUBMIT','NOTIFICATION_VIEW');

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM `role` r JOIN permission p
WHERE r.code = 'WORKER'
  AND p.code IN ('TASK_VIEW_SELF','TASK_COMPLETE','TASK_RETURN','TRANSFER_REQUEST','ON_DUTY_TOGGLE','INVENTORY_USE','TICKET_VIEW_ASSIGNED','TICKET_CHAT','NOTIFICATION_VIEW');

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id FROM `role` r JOIN permission p
WHERE r.code = 'ADMIN'
  AND p.code IN ('TICKET_VIEW_ALL','DISPATCH_MANAGE','TRANSFER_APPROVE','SLA_MANAGE','INVENTORY_MANAGE','ASSESSMENT_VIEW','USER_MANAGE','CATEGORY_MANAGE','KB_MANAGE','AUDIT_VIEW','DASHBOARD_VIEW','NOTIFICATION_VIEW');

INSERT INTO category (name, description, sort_order) VALUES
('照明', '灯具、灯管、开关', 10),
('水电', '漏水、水管、跳闸、插座', 20),
('网络', '断网、网线、路由、信号', 30),
('家具', '桌椅、门窗、柜锁', 40);