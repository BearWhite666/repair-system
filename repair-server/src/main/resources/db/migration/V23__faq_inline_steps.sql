-- FAQ 内联安全观察步骤；保留所有历史引用、顺序和旧外键。
ALTER TABLE kb_version_action
    MODIFY COLUMN action_id BIGINT UNSIGNED NULL,
    MODIFY COLUMN action_version INT UNSIGNED NULL,
    ADD COLUMN inline_template VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NULL,
    ADD CONSTRAINT chk_kb_step_kind CHECK (
        (inline_template IS NULL AND action_id IS NOT NULL AND action_version IS NOT NULL)
        OR (inline_template IS NOT NULL AND inline_template IN ('OBSERVE_LOCATION', 'OBSERVE_VISIBLE_STATUS', 'READ_VISIBLE_LABEL')
            AND action_id IS NULL AND action_version IS NULL)
    );
