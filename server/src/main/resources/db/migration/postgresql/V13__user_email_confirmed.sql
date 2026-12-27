-- Whether the email address was set by a superadmin or a sign-in provider. Users can change their own address
-- without proving that it is theirs, so such an address must not link an external identity to the account.

ALTER TABLE "user" ADD COLUMN IF NOT EXISTS email_confirmed BOOLEAN DEFAULT TRUE NOT NULL;
COMMENT ON COLUMN "user".email_confirmed IS '邮箱是否由超级管理员或第三方登录确认';
