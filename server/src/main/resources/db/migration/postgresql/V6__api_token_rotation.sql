-- When an API token's value was last replaced (rotation). Its lifetime is counted from here, so rotating
-- resets the expiry to the same duration. Null: never rotated, the lifetime starts at created_at.

ALTER TABLE api_token ADD COLUMN IF NOT EXISTS rotated_at TIMESTAMP;
COMMENT ON COLUMN api_token.rotated_at IS '最近一次轮换时间（空为未轮换）';
