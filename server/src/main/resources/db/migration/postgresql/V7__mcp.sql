-- MCP (Model Context Protocol): the name of the client an audited request came from (the MCP client, or the
-- User-Agent), and one-time private key download links. audit_log.client gains the value MCP.

ALTER TABLE audit_log ADD COLUMN IF NOT EXISTS client_name VARCHAR(128);
COMMENT ON COLUMN audit_log.client_name IS '客户端名称（MCP 客户端或 User-Agent）';

CREATE TABLE IF NOT EXISTS privkey_ticket (
    id BIGSERIAL PRIMARY KEY,
    ticket_hash VARCHAR(64) NOT NULL,
    cert_uuid VARCHAR(100) NOT NULL,
    uid INT NOT NULL,
    api_token_uuid VARCHAR(100),
    created_at TIMESTAMP(3) NOT NULL,
    expires_at TIMESTAMP(3) NOT NULL,
    used_at TIMESTAMP(3),
    CONSTRAINT privkey_ticket_hash_uk UNIQUE (ticket_hash)
);
CREATE INDEX IF NOT EXISTS privkey_ticket_expires_idx ON privkey_ticket (expires_at);
COMMENT ON TABLE privkey_ticket IS '一次性私钥下载凭据';
