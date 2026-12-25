-- OIDC / OAuth2 sign-in providers managed in the web UI. A row with the id of a provider from the environment
-- replaces it. Client secrets are encrypted with the RSA key that protects private keys.

create table if not exists oidc_provider
(
    provider_id         varchar(50) not null comment '提供商标识，用于回调地址和外部身份绑定',
    name                varchar(100) not null comment '显示名称',
    logo                text not null comment '图标地址或 data URL',
    enabled             tinyint(1) not null comment '是否启用',
    client_id           varchar(500) not null comment '客户端 ID',
    client_secret       text not null comment '客户端密钥（RSA 加密）',
    scopes              varchar(500) not null comment '授权范围，逗号分隔',
    auth_method         varchar(30) not null comment '客户端认证方式',
    issuer              varchar(500) not null comment '签发者',
    authorization_uri   varchar(500) not null comment '授权端点',
    token_uri           varchar(500) not null comment '令牌端点',
    user_info_uri       varchar(500) not null comment '用户信息端点',
    jwk_set_uri         varchar(500) not null comment '公钥地址',
    user_name_attribute varchar(100) not null comment '用户标识字段',
    created_at          datetime(3) not null comment '创建时间',
    updated_by          varchar(100) null comment '修改人',
    updated_at          datetime(3) not null comment '修改时间',
    constraint oidc_provider_pk primary key (provider_id)
) comment '在网页中管理的第三方登录提供商，与环境变量中的同名提供商冲突时优先';
