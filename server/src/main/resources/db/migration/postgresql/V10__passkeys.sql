-- Passkeys (WebAuthn): the public keys users sign in and confirm sensitive operations with, and answered challenges,
-- kept until they expire so that none is accepted twice.

create table if not exists passkey
(
    uuid            varchar(100) not null,
    uid             int not null,
    name            varchar(100) not null,
    credential_hash varchar(64) not null,
    credential_id   varchar(1400) not null,
    credential_data text not null,
    user_handle     varchar(100) not null,
    aaguid          varchar(36) null,
    transports      varchar(200) null,
    sign_count      bigint not null default 0,
    backup_eligible boolean not null,
    backed_up       boolean not null,
    created_at      timestamp(3) not null,
    last_used_at    timestamp(3) null,
    constraint passkey_pk primary key (uuid),
    constraint passkey_credential_uk unique (credential_hash)
);
create index if not exists passkey_uid_idx on passkey (uid);
comment on table passkey is '通行密钥';
comment on column passkey.uuid is 'UUID';
comment on column passkey.uid is '所属用户';
comment on column passkey.name is '名称';
comment on column passkey.credential_hash is '凭据 ID 的 SHA-256';
comment on column passkey.credential_id is '凭据 ID（Base64URL）';
comment on column passkey.credential_data is 'AAGUID、凭据 ID 与公钥（Base64URL）';
comment on column passkey.user_handle is 'WebAuthn 用户标识，不含个人信息';
comment on column passkey.aaguid is '认证器型号';
comment on column passkey.transports is '传输方式';
comment on column passkey.sign_count is '签名计数';
comment on column passkey.backup_eligible is '是否可同步';
comment on column passkey.backed_up is '是否已同步';
comment on column passkey.created_at is '创建时间';
comment on column passkey.last_used_at is '最近使用时间';

create table if not exists passkey_challenge
(
    challenge_hash varchar(64) not null,
    expires_at     timestamp(3) not null,
    constraint passkey_challenge_pk primary key (challenge_hash)
);
create index if not exists passkey_challenge_expires_idx on passkey_challenge (expires_at);
comment on table passkey_challenge is '已使用的通行密钥质询';
