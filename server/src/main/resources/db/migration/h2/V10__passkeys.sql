-- Passkeys (WebAuthn): the public keys users sign in and confirm sensitive operations with, and answered challenges,
-- kept until they expire so that none is accepted twice.

create table if not exists "passkey"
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
create index if not exists passkey_uid_idx on "passkey" (uid);

create table if not exists "passkey_challenge"
(
    challenge_hash varchar(64) not null,
    expires_at     timestamp(3) not null,
    constraint passkey_challenge_pk primary key (challenge_hash)
);
create index if not exists passkey_challenge_expires_idx on "passkey_challenge" (expires_at);
