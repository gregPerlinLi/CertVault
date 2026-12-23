-- OAuth 2.1 authorization server: registered clients (dynamic registration and cached metadata documents),
-- authorizations with their current tokens, and refresh tokens already replaced (to detect reuse).
-- Codes and tokens are stored as SHA-256 hashes only.

create table if not exists oauth_client
(
    id            varchar(100) not null,
    client_id     varchar(500) not null,
    kind          varchar(10) not null,
    client_name   varchar(200) not null,
    client_uri    varchar(500) null,
    redirect_uris varchar(4000) not null,
    created_at    timestamp(3) not null,
    expires_at    timestamp(3) null,
    constraint oauth_client_pk primary key (id),
    constraint oauth_client_client_id_uk unique (client_id)
);
create index if not exists oauth_client_created_idx on oauth_client (created_at);
comment on table oauth_client is 'OAuth 客户端（动态注册与元数据文档缓存）';

create table if not exists oauth_authorization
(
    id                 varchar(100) not null,
    version            int not null default 0,
    client_ref         varchar(100) not null,
    client_id          varchar(500) not null,
    client_name        varchar(200) not null,
    grant_type         varchar(100) not null,
    status             varchar(10) not null,
    uid                int null,
    username           varchar(100) null,
    resource_uri       varchar(500) not null,
    requested_scopes   varchar(1000) not null,
    scopes             varchar(1000) null,
    redirect_uri       varchar(2000) null,
    client_state       varchar(2000) null,
    code_challenge     varchar(200) null,
    request_ip         varchar(100) null,
    request_agent      varchar(500) null,
    state_hash         varchar(64) null,
    code_hash          varchar(64) null,
    code_expires_at    timestamp(3) null,
    code_used          boolean not null default false,
    device_code_hash   varchar(64) null,
    user_code_hash     varchar(64) null,
    last_polled_at     timestamp(3) null,
    access_hash        varchar(64) null,
    access_scopes      varchar(1000) null,
    access_issued_at   timestamp(3) null,
    access_expires_at  timestamp(3) null,
    refresh_hash       varchar(64) null,
    refresh_issued_at  timestamp(3) null,
    refresh_expires_at timestamp(3) null,
    created_at         timestamp(3) not null,
    expires_at         timestamp(3) not null,
    approved_at        timestamp(3) null,
    last_used_at       timestamp(3) null,
    constraint oauth_authorization_pk primary key (id),
    constraint oauth_authorization_state_hash_uk unique (state_hash),
    constraint oauth_authorization_code_hash_uk unique (code_hash),
    constraint oauth_authorization_device_code_hash_uk unique (device_code_hash),
    constraint oauth_authorization_user_code_hash_uk unique (user_code_hash),
    constraint oauth_authorization_access_hash_uk unique (access_hash),
    constraint oauth_authorization_refresh_hash_uk unique (refresh_hash)
);
create index if not exists oauth_authorization_uid_idx on oauth_authorization (uid, status);
create index if not exists oauth_authorization_client_idx on oauth_authorization (client_ref);
create index if not exists oauth_authorization_expires_idx on oauth_authorization (expires_at);
comment on table oauth_authorization is 'OAuth 授权及其当前令牌（仅存哈希）';

create table if not exists oauth_refresh_history
(
    token_hash       varchar(64) not null,
    authorization_id varchar(100) not null,
    used_at          timestamp(3) not null,
    expires_at       timestamp(3) not null,
    constraint oauth_refresh_history_pk primary key (token_hash)
);
create index if not exists oauth_refresh_history_auth_idx on oauth_refresh_history (authorization_id);
create index if not exists oauth_refresh_history_expires_idx on oauth_refresh_history (expires_at);
comment on table oauth_refresh_history is '已被轮换的 OAuth 刷新令牌（用于检测重复使用）';
