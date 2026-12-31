-- User groups that can grant a role to all members, and whose members can come from sign-in providers.
-- "user".role is the role in effect: the highest of own_role and the roles of the groups.

ALTER TABLE "user" ADD COLUMN IF NOT EXISTS own_role INT;
UPDATE "user" SET own_role = role;
COMMENT ON COLUMN "user".own_role IS '个人角色；role 为生效角色，取个人角色和群组角色中最高的';

CREATE TABLE IF NOT EXISTS user_group (
    id BIGSERIAL PRIMARY KEY,
    uuid VARCHAR(36) NOT NULL,
    name VARCHAR(300) NOT NULL,
    description VARCHAR(500),
    role INT,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    CONSTRAINT user_group_uuid_uk UNIQUE (uuid),
    CONSTRAINT user_group_name_uk UNIQUE (name)
);
COMMENT ON TABLE user_group IS '用户群组';

CREATE TABLE IF NOT EXISTS user_group_mapping (
    id BIGSERIAL PRIMARY KEY,
    group_id BIGINT NOT NULL,
    provider VARCHAR(50) NOT NULL,
    external_name VARCHAR(255) NOT NULL,
    CONSTRAINT user_group_mapping_uk UNIQUE (group_id, provider, external_name)
);
CREATE INDEX IF NOT EXISTS user_group_mapping_provider_idx ON user_group_mapping (provider, external_name);
COMMENT ON TABLE user_group_mapping IS '群组与第三方群组的关联';

CREATE TABLE IF NOT EXISTS user_group_member (
    id BIGSERIAL PRIMARY KEY,
    group_id BIGINT NOT NULL,
    uid INT NOT NULL,
    mapping_id BIGINT NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    CONSTRAINT user_group_member_uk UNIQUE (group_id, uid, mapping_id)
);
CREATE INDEX IF NOT EXISTS user_group_member_uid_idx ON user_group_member (uid);
CREATE INDEX IF NOT EXISTS user_group_member_mapping_idx ON user_group_member (mapping_id);
COMMENT ON TABLE user_group_member IS '群组成员';
COMMENT ON COLUMN user_group_member.mapping_id IS '由哪个关联同步而来，0 为手动添加';

ALTER TABLE oidc_provider ADD COLUMN IF NOT EXISTS group_sync BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE oidc_provider ADD COLUMN IF NOT EXISTS group_claim VARCHAR(200) NOT NULL DEFAULT 'groups';
ALTER TABLE oidc_provider ADD COLUMN IF NOT EXISTS group_auto_create BOOLEAN NOT NULL DEFAULT FALSE;
