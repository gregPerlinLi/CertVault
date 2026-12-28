-- Fine-grained API token permissions under the read / write / admin scopes, comma separated.
-- Existing tokens get an empty value, which keeps their behaviour: their scopes alone decide.

ALTER TABLE "api_token" ADD COLUMN IF NOT EXISTS permissions varchar(500) default '' not null;
