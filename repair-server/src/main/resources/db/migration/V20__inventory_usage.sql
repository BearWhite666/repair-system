CREATE TABLE inventory_item (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    sku_code VARCHAR(64) NOT NULL,
    name VARCHAR(100) NOT NULL,
    spec VARCHAR(120) NOT NULL,
    unit VARCHAR(16) NOT NULL,
    on_hand INT NOT NULL DEFAULT 0,
    low_threshold INT NOT NULL DEFAULT 0,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    metadata_version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT uk_inventory_sku UNIQUE (sku_code),
    CONSTRAINT chk_inventory_qty CHECK (on_hand BETWEEN 0 AND 1000000000 AND low_threshold BETWEEN 0 AND 1000000000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE INDEX idx_inventory_enabled_name ON inventory_item(enabled, name, id);

CREATE TABLE inventory_movement (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    item_id BIGINT UNSIGNED NOT NULL,
    direction VARCHAR(3) NOT NULL,
    reason_type VARCHAR(20) NOT NULL,
    positive_qty INT NOT NULL,
    before_qty INT NOT NULL,
    after_qty INT NOT NULL,
    actor_id BIGINT UNSIGNED NOT NULL,
    happened_at DATETIME(3) NOT NULL,
    reason VARCHAR(300),
    ticket_id BIGINT UNSIGNED,
    completion_log_id BIGINT UNSIGNED,
    completion_version INT,
    sku_snapshot VARCHAR(64) NOT NULL,
    name_snapshot VARCHAR(100) NOT NULL,
    spec_snapshot VARCHAR(120) NOT NULL,
    unit_snapshot VARCHAR(16) NOT NULL,
    manual_command_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin,
    original_movement_id BIGINT UNSIGNED,
    CONSTRAINT fk_inventory_movement_item FOREIGN KEY (item_id) REFERENCES inventory_item(id),
    CONSTRAINT fk_inventory_movement_actor FOREIGN KEY (actor_id) REFERENCES user_account(id),
    CONSTRAINT fk_inventory_movement_ticket FOREIGN KEY (ticket_id) REFERENCES ticket(id),
    CONSTRAINT fk_inventory_movement_log FOREIGN KEY (completion_log_id) REFERENCES ticket_log(id),
    CONSTRAINT fk_inventory_movement_origin FOREIGN KEY (original_movement_id) REFERENCES inventory_movement(id),
    CONSTRAINT uk_inventory_completion UNIQUE (completion_log_id, item_id),
    CONSTRAINT uk_inventory_manual_command UNIQUE (actor_id, manual_command_key),
    CONSTRAINT chk_inventory_movement_qty CHECK (
        positive_qty BETWEEN 1 AND 1000000000 AND before_qty BETWEEN 0 AND 1000000000 AND after_qty BETWEEN 0 AND 1000000000
        AND ((direction='IN' AND after_qty=before_qty+positive_qty) OR (direction='OUT' AND after_qty=before_qty-positive_qty))
    ),
    CONSTRAINT chk_inventory_movement_scope CHECK (
        (reason_type='COMPLETION_USE' AND direction='OUT' AND ticket_id IS NOT NULL AND completion_log_id IS NOT NULL
            AND completion_version IS NOT NULL AND manual_command_key IS NULL AND original_movement_id IS NULL)
        OR (reason_type IN ('RECEIPT','MANUAL_OUT','ADJUST_IN','ADJUST_OUT','RETURN') AND ticket_id IS NULL
            AND completion_log_id IS NULL AND completion_version IS NULL AND manual_command_key IS NOT NULL
            AND ((reason_type='RETURN' AND original_movement_id IS NOT NULL)
                OR (reason_type<>'RETURN' AND original_movement_id IS NULL)))
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE INDEX idx_inventory_movement_item_time ON inventory_movement(item_id, happened_at, id);
CREATE INDEX idx_inventory_movement_time ON inventory_movement(happened_at, id);
CREATE INDEX idx_inventory_movement_ticket ON inventory_movement(ticket_id, completion_log_id);
CREATE INDEX idx_inventory_movement_origin ON inventory_movement(original_movement_id);
