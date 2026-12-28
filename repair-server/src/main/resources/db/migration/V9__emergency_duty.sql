CREATE TABLE emergency_duty_guard (
    id INT PRIMARY KEY CHECK (id = 1)
);
INSERT INTO emergency_duty_guard(id) VALUES (1);

CREATE TABLE emergency_duty_shift (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    days_mask INT NOT NULL CHECK (days_mask BETWEEN 1 AND 127),
    start_minute INT NOT NULL CHECK (start_minute BETWEEN 0 AND 1439),
    end_minute INT NOT NULL CHECK (end_minute BETWEEN 0 AND 1439),
    primary_id BIGINT NOT NULL,
    backup_id BIGINT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version INT NOT NULL DEFAULT 0,
    updated_by BIGINT NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    CHECK (primary_id <> backup_id),
    CHECK (start_minute <> end_minute)
);
CREATE INDEX idx_emergency_shift_enabled ON emergency_duty_shift(enabled,id);

ALTER TABLE emergency_case MODIFY COLUMN primary_id BIGINT NULL,
    MODIFY COLUMN backup_id BIGINT NULL,
    MODIFY COLUMN supervisor BIGINT NULL,
    MODIFY COLUMN owner_id BIGINT NULL;
ALTER TABLE emergency_case ADD COLUMN workflow_mode VARCHAR(12) NOT NULL DEFAULT 'SIMULATION';
ALTER TABLE emergency_case ADD COLUMN duty_state VARCHAR(20) NOT NULL DEFAULT 'LEGACY';
ALTER TABLE emergency_case ADD COLUMN shift_id BIGINT NULL;
ALTER TABLE emergency_case ADD COLUMN shift_version INT NULL;
ALTER TABLE emergency_case ADD COLUMN shift_start TIMESTAMP(3) NULL;
ALTER TABLE emergency_case ADD COLUMN routing_generation INT NOT NULL DEFAULT 0;
ALTER TABLE emergency_case ADD COLUMN route_claim_token VARCHAR(64) NULL;
ALTER TABLE emergency_case ADD COLUMN route_lease_until TIMESTAMP(3) NULL;
ALTER TABLE emergency_case ADD COLUMN reminder_at TIMESTAMP(3) NULL;
ALTER TABLE emergency_case ADD COLUMN reminder_number INT NOT NULL DEFAULT 0;
CREATE INDEX idx_emergency_production_due ON emergency_case(workflow_mode,phase,deadline,id);
CREATE INDEX idx_emergency_production_reminder ON emergency_case(workflow_mode,duty_state,reminder_at,id);

ALTER TABLE dispatch_event ADD COLUMN emergency_case_id BIGINT NULL;
ALTER TABLE notification ADD COLUMN emergency_case_id BIGINT NULL;
