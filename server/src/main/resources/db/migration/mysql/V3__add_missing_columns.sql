-- Add the columns that were introduced after their table first shipped.
--
-- Before Flyway, the schema was applied with CREATE TABLE IF NOT EXISTS on every start, so missing tables
-- were created (see V2) but columns added to existing tables later were never applied. On a database
-- created from V1 this changes nothing.
--
--   ca.algorithm, ca.key_size                 added in 1.x (2025-04-21)
--   certificate.algorithm, certificate.key_size
--   login_record.region / province / city     added in 1.x (2025-04-11)
--
-- MySQL 8.0 has no ADD COLUMN IF NOT EXISTS, hence the helper procedure.

DROP PROCEDURE IF EXISTS cv_add_column;

CREATE PROCEDURE cv_add_column(IN tbl VARCHAR(64), IN col VARCHAR(64), IN definition VARCHAR(500))
BEGIN
    IF NOT EXISTS (SELECT 1
                   FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE()
                     AND TABLE_NAME = tbl
                     AND COLUMN_NAME = col) THEN
        SET @ddl = CONCAT('ALTER TABLE `', tbl, '` ADD COLUMN `', col, '` ', definition);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END;

CALL cv_add_column('ca', 'algorithm', 'varchar(10) default ''RSA'' comment ''签名算法'' AFTER uuid');
CALL cv_add_column('ca', 'key_size', 'int default 2048 comment ''密钥长度'' AFTER algorithm');
CALL cv_add_column('certificate', 'algorithm', 'varchar(10) default ''RSA'' comment ''签名算法'' AFTER uuid');
CALL cv_add_column('certificate', 'key_size', 'int default 2048 comment ''密钥长度'' AFTER algorithm');
CALL cv_add_column('login_record', 'region', 'varchar(50) default ''Unknown'' comment ''国家/地区''');
CALL cv_add_column('login_record', 'province', 'varchar(50) default ''Unknown'' comment ''省份/州''');
CALL cv_add_column('login_record', 'city', 'varchar(50) default ''Unknown'' comment ''城市''');

DROP PROCEDURE cv_add_column;
