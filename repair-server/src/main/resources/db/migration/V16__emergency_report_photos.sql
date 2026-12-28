-- 本轮险情原始登记与现场照片分别保留，旧登记/附件不做回填或改写。
CREATE TABLE emergency_report_attachment (
    reporter BIGINT NOT NULL,
    request_key VARCHAR(64) NOT NULL,
    attachment_id BIGINT UNSIGNED NOT NULL,
    photo_position INT NOT NULL CHECK (photo_position BETWEEN 0 AND 2),
    PRIMARY KEY (reporter, request_key, photo_position),
    UNIQUE (attachment_id),
    FOREIGN KEY (reporter, request_key) REFERENCES emergency_report(reporter, request_key),
    FOREIGN KEY (attachment_id) REFERENCES file_attachment(id)
);
