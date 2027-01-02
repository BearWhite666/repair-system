-- 普通 FAQ 解决说明；历史版本保留空值，不回填旧自查内容。
ALTER TABLE kb_entry_version ADD COLUMN answer_text TEXT NULL;
