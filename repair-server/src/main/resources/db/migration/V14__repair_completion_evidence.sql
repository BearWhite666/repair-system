-- 每轮维修完成的可选说明与现场照片，只引用真实的完成日志。
ALTER TABLE ticket_log ADD COLUMN repair_note VARCHAR(500) NULL;
ALTER TABLE file_attachment ADD COLUMN repair_log_id BIGINT UNSIGNED NULL;
ALTER TABLE file_attachment ADD COLUMN repair_version INT NULL;
ALTER TABLE file_attachment ADD CONSTRAINT fk_file_repair_log FOREIGN KEY (repair_log_id) REFERENCES ticket_log(id);
CREATE INDEX idx_file_repair_log ON file_attachment(repair_log_id);
