-- Whether the email address was set by a superadmin or a sign-in provider. Users can change their own address
-- without proving that it is theirs, so such an address must not link an external identity to the account.

ALTER TABLE `user`
    ADD COLUMN email_confirmed tinyint(1) default 1 not null comment '邮箱是否由超级管理员或第三方登录确认' AFTER email;
