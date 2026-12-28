-- Private key exports asked for by the CertVault CLI and approved by the user in the web UI. No key is stored here:
-- it is encrypted for the public key of the request when the CLI collects it.

create table if not exists cli_request
(
    id             bigint auto_increment comment 'ID'
        primary key,
    uuid           varchar(36)   not null comment '请求 UUID',
    uid            int           not null comment '发起并可批准的用户 ID',
    credential     varchar(150)  not null comment '发起请求的 API 令牌或 OAuth 授权，只有它能领取',
    sign_in        varchar(10)   not null comment '登录方式：TOKEN、OAUTH',
    sign_in_name   varchar(128)  null comment 'API 令牌或应用名称',
    public_key     varchar(64)   not null comment 'CLI 的临时公钥（X25519，Base64）',
    cert_uuids     varchar(1000) not null comment 'SSL 证书 UUID（逗号分隔）',
    host_name      varchar(128)  null comment 'CLI 上报的主机名',
    client_version varchar(64)   null comment 'CLI 上报的版本',
    request_ip     varchar(64)   null comment '请求 IP',
    status         varchar(16)   not null comment 'PENDING、APPROVED、REJECTED、COLLECTED、CANCELLED',
    created_at     datetime(3)   not null comment '创建时间',
    expires_at     datetime(3)   not null comment '过期时间',
    decided_at     datetime(3)   null comment '批准或拒绝时间',
    collected_at   datetime(3)   null comment '领取时间',
    constraint cli_request_uuid_uk
        unique (uuid),
    index cli_request_uid_idx (uid, created_at),
    index cli_request_created_idx (created_at)
)
    comment 'CLI 私钥导出请求';
