-- Kept in step with the MySQL and PostgreSQL migrations. H2 is only used in tests, where the database is
-- always created from V1, so this changes nothing.

alter table "ca" add column if not exists algorithm varchar(10) default 'RSA';
alter table "ca" add column if not exists key_size int default 2048;
alter table "certificate" add column if not exists algorithm varchar(10) default 'RSA';
alter table "certificate" add column if not exists key_size int default 2048;
alter table "login_record" add column if not exists region varchar(50) default 'Unknown';
alter table "login_record" add column if not exists province varchar(50) default 'Unknown';
alter table "login_record" add column if not exists city varchar(50) default 'Unknown';
