-- Certificate revocation: serial numbers of every certificate ever issued (including versions replaced by
-- renewal), revocations, and the current signed CRL of each CA.

CREATE TABLE IF NOT EXISTS cert_serial (
    id BIGSERIAL PRIMARY KEY,
    issuer_uuid VARCHAR(100) NOT NULL,
    serial_hex VARCHAR(64) NOT NULL,
    target_type VARCHAR(10) NOT NULL,
    target_uuid VARCHAR(100) NOT NULL,
    not_after TIMESTAMP NOT NULL,
    issued_at TIMESTAMP(3) NOT NULL,
    CONSTRAINT cert_serial_uk UNIQUE (issuer_uuid, serial_hex)
);
CREATE INDEX IF NOT EXISTS cert_serial_target_idx ON cert_serial (target_type, target_uuid);
COMMENT ON TABLE cert_serial IS '已签发证书的序列号（含续期前的历史版本）';

CREATE TABLE IF NOT EXISTS revocation (
    id BIGSERIAL PRIMARY KEY,
    issuer_uuid VARCHAR(100) NOT NULL,
    serial_hex VARCHAR(64) NOT NULL,
    target_type VARCHAR(10) NOT NULL,
    target_uuid VARCHAR(100) NOT NULL,
    reason INT NOT NULL DEFAULT 0,
    revoked_at TIMESTAMP(3) NOT NULL,
    invalidity_date TIMESTAMP(3),
    not_after TIMESTAMP NOT NULL,
    revoked_by INT,
    CONSTRAINT revocation_uk UNIQUE (issuer_uuid, serial_hex)
);
CREATE INDEX IF NOT EXISTS revocation_issuer_idx ON revocation (issuer_uuid, not_after);
CREATE INDEX IF NOT EXISTS revocation_target_idx ON revocation (target_type, target_uuid);
COMMENT ON TABLE revocation IS '证书吊销记录';
COMMENT ON COLUMN revocation.reason IS 'RFC 5280 CRLReason';

CREATE TABLE IF NOT EXISTS crl (
    issuer_uuid VARCHAR(100) NOT NULL PRIMARY KEY,
    crl_number BIGINT NOT NULL,
    this_update TIMESTAMP(3) NOT NULL,
    next_update TIMESTAMP(3) NOT NULL,
    der BYTEA NOT NULL,
    etag VARCHAR(80) NOT NULL
);
COMMENT ON TABLE crl IS '各 CA 当前的 CRL';
