ALTER TABLE user_profile ADD COLUMN email VARCHAR(254) NULL;

CREATE TABLE profile_avatar (
    user_id BIGINT UNSIGNED PRIMARY KEY,
    mime VARCHAR(16) NOT NULL,
    content MEDIUMBLOB NOT NULL,
    CONSTRAINT fk_profile_avatar_profile FOREIGN KEY (user_id) REFERENCES user_profile(user_id) ON DELETE CASCADE,
    CONSTRAINT ck_profile_avatar_mime CHECK (mime IN ('image/jpeg','image/png'))
);
