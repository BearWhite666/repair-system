ALTER TABLE user_numbering_org ADD COLUMN person_type VARCHAR(12) NULL;
ALTER TABLE user_numbering_org ADD CONSTRAINT ck_user_numbering_org_person_type CHECK (person_type IN ('STUDENT','STAFF'));

CREATE TABLE user_building_option (
    building_code VARCHAR(64) PRIMARY KEY,
    campus_name VARCHAR(64) NOT NULL,
    zone_name VARCHAR(64) NULL,
    building_name VARCHAR(64) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

ALTER TABLE user_profile ADD COLUMN current_org_code CHAR(4) NULL;
ALTER TABLE user_profile ADD COLUMN building_code VARCHAR(64) NULL;
ALTER TABLE user_profile ADD CONSTRAINT fk_user_profile_current_org FOREIGN KEY (current_org_code) REFERENCES user_numbering_org(org_code);
ALTER TABLE user_profile ADD CONSTRAINT fk_user_profile_building FOREIGN KEY (building_code) REFERENCES user_building_option(building_code);
