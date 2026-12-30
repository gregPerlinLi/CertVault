-- Messages for users: requests to answer, expiry reminders, account and CA changes, announcements.
-- What is written about a CLI request is read from the request itself.

CREATE TABLE IF NOT EXISTS user_message (
    id BIGSERIAL PRIMARY KEY,
    uuid VARCHAR(36) NOT NULL,
    uid INT NOT NULL,
    kind VARCHAR(32) NOT NULL,
    ref_id VARCHAR(100),
    data TEXT,
    dedupe_key VARCHAR(160),
    created_at TIMESTAMP(3) NOT NULL,
    read_at TIMESTAMP(3),
    CONSTRAINT user_message_uuid_uk UNIQUE (uuid),
    CONSTRAINT user_message_dedupe_uk UNIQUE (uid, dedupe_key)
);
CREATE INDEX IF NOT EXISTS user_message_uid_idx ON user_message (uid, created_at);
CREATE INDEX IF NOT EXISTS user_message_ref_idx ON user_message (ref_id);
CREATE INDEX IF NOT EXISTS user_message_created_idx ON user_message (created_at);
COMMENT ON TABLE user_message IS '用户消息';

INSERT INTO user_message (uuid, uid, kind, ref_id, created_at, read_at)
SELECT uuid, uid, 'CLI_REQUEST', uuid, created_at, created_at FROM cli_request;
