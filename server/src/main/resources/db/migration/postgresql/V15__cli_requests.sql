-- Private key exports asked for by the CertVault CLI and approved by the user in the web UI. No key is stored here:
-- it is encrypted for the public key of the request when the CLI collects it.

CREATE TABLE IF NOT EXISTS cli_request (
    id BIGSERIAL PRIMARY KEY,
    uuid VARCHAR(36) NOT NULL,
    uid INT NOT NULL,
    credential VARCHAR(150) NOT NULL,
    sign_in VARCHAR(10) NOT NULL,
    sign_in_name VARCHAR(128),
    public_key VARCHAR(64) NOT NULL,
    cert_uuids VARCHAR(1000) NOT NULL,
    host_name VARCHAR(128),
    client_version VARCHAR(64),
    request_ip VARCHAR(64),
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    expires_at TIMESTAMP(3) NOT NULL,
    decided_at TIMESTAMP(3),
    collected_at TIMESTAMP(3),
    CONSTRAINT cli_request_uuid_uk UNIQUE (uuid)
);
CREATE INDEX IF NOT EXISTS cli_request_uid_idx ON cli_request (uid, created_at);
CREATE INDEX IF NOT EXISTS cli_request_created_idx ON cli_request (created_at);
COMMENT ON TABLE cli_request IS 'CLI 私钥导出请求';
