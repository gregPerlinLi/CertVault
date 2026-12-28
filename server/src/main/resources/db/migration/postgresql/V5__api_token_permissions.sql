-- Fine-grained API token permissions under the read / write / admin scopes, comma separated.
-- Existing tokens get an empty value, which keeps their behaviour: their scopes alone decide.

ALTER TABLE api_token ADD COLUMN IF NOT EXISTS permissions VARCHAR(500) DEFAULT '' NOT NULL;
COMMENT ON COLUMN api_token.permissions IS '细粒度权限（逗号分隔，空为仅按权限范围）';
