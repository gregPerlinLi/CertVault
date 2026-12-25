-- OIDC / OAuth2 sign-in providers managed in the web UI. A row with the id of a provider from the environment
-- replaces it. Client secrets are encrypted with the RSA key that protects private keys.

create table if not exists oidc_provider
(
    provider_id         varchar(50) not null,
    name                varchar(100) not null,
    logo                text not null,
    enabled             boolean not null,
    client_id           varchar(500) not null,
    client_secret       text not null,
    scopes              varchar(500) not null,
    auth_method         varchar(30) not null,
    issuer              varchar(500) not null,
    authorization_uri   varchar(500) not null,
    token_uri           varchar(500) not null,
    user_info_uri       varchar(500) not null,
    jwk_set_uri         varchar(500) not null,
    user_name_attribute varchar(100) not null,
    created_at          timestamp(3) not null,
    updated_by          varchar(100) null,
    updated_at          timestamp(3) not null,
    constraint oidc_provider_pk primary key (provider_id)
);
comment on table oidc_provider is '在网页中管理的第三方登录提供商，与环境变量中的同名提供商冲突时优先';
comment on column oidc_provider.provider_id is '提供商标识，用于回调地址和外部身份绑定';
comment on column oidc_provider.client_secret is '客户端密钥（RSA 加密）';
