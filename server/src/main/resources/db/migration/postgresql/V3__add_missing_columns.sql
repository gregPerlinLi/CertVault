-- Add the columns that were introduced after their table first shipped.
--
-- Before Flyway, the schema was applied with CREATE TABLE IF NOT EXISTS on every start, so missing tables
-- were created (see V2) but columns added to existing tables later were never applied. On a database
-- created from V1 this changes nothing.
--
--   ca.algorithm, ca.key_size                 added in 1.x (2025-04-21)
--   certificate.algorithm, certificate.key_size
--   login_record.region / province / city     added in 1.x (2025-04-11)

ALTER TABLE ca ADD COLUMN IF NOT EXISTS algorithm VARCHAR(10) DEFAULT 'RSA';
ALTER TABLE ca ADD COLUMN IF NOT EXISTS key_size INT DEFAULT 2048;
ALTER TABLE certificate ADD COLUMN IF NOT EXISTS algorithm VARCHAR(10) DEFAULT 'RSA';
ALTER TABLE certificate ADD COLUMN IF NOT EXISTS key_size INT DEFAULT 2048;
ALTER TABLE login_record ADD COLUMN IF NOT EXISTS region VARCHAR(50) DEFAULT 'Unknown';
ALTER TABLE login_record ADD COLUMN IF NOT EXISTS province VARCHAR(50) DEFAULT 'Unknown';
ALTER TABLE login_record ADD COLUMN IF NOT EXISTS city VARCHAR(50) DEFAULT 'Unknown';

COMMENT ON COLUMN ca.algorithm IS '签名算法';
COMMENT ON COLUMN ca.key_size IS '密钥长度';
COMMENT ON COLUMN certificate.algorithm IS '签名算法';
COMMENT ON COLUMN certificate.key_size IS '密钥长度';
COMMENT ON COLUMN login_record.region IS '国家/地区';
COMMENT ON COLUMN login_record.province IS '省份/州';
COMMENT ON COLUMN login_record.city IS '城市';
