-- Passkeys (WebAuthn): the public keys users sign in and confirm sensitive operations with, and answered challenges,
-- kept until they expire so that none is accepted twice.

create table if not exists passkey
(
    uuid            varchar(100) not null comment 'UUID',
    uid             int not null comment '所属用户',
    name            varchar(100) not null comment '名称',
    credential_hash varchar(64) not null comment '凭据 ID 的 SHA-256',
    credential_id   varchar(1400) not null comment '凭据 ID（Base64URL）',
    credential_data text not null comment 'AAGUID、凭据 ID 与公钥（Base64URL）',
    user_handle     varchar(100) not null comment 'WebAuthn 用户标识，不含个人信息',
    aaguid          varchar(36) null comment '认证器型号',
    transports      varchar(200) null comment '传输方式',
    sign_count      bigint not null default 0 comment '签名计数',
    backup_eligible tinyint(1) not null comment '是否可同步',
    backed_up       tinyint(1) not null comment '是否已同步',
    created_at      datetime(3) not null comment '创建时间',
    last_used_at    datetime(3) null comment '最近使用时间',
    constraint passkey_pk primary key (uuid),
    constraint passkey_credential_uk unique (credential_hash),
    index passkey_uid_idx (uid)
) comment '通行密钥';

create table if not exists passkey_challenge
(
    challenge_hash varchar(64) not null comment '质询的 SHA-256',
    expires_at     datetime(3) not null comment '失效时间',
    constraint passkey_challenge_pk primary key (challenge_hash),
    index passkey_challenge_expires_idx (expires_at)
) comment '已使用的通行密钥质询';
