-- MCP (Model Context Protocol): the name of the client an audited request came from (the MCP client, or the
-- User-Agent), and one-time private key download links. audit_log.client gains the value MCP.

ALTER TABLE audit_log
    ADD COLUMN client_name varchar(128) null comment '客户端名称（MCP 客户端或 User-Agent）' AFTER client;

create table if not exists privkey_ticket
(
    id           bigint auto_increment comment 'ID'
        primary key,
    ticket_hash  varchar(64)  not null comment '下载凭据哈希（SHA-256）',
    cert_uuid    varchar(100) not null comment 'SSL 证书 UUID',
    uid          int          not null comment '可使用的用户 ID',
    api_token_uuid varchar(100) null comment '签发凭据的 API 令牌',
    created_at   datetime(3)  not null comment '创建时间',
    expires_at   datetime(3)  not null comment '过期时间',
    used_at      datetime(3)  null comment '使用时间（空为未使用）',
    constraint privkey_ticket_hash_uk
        unique (ticket_hash),
    index privkey_ticket_expires_idx (expires_at)
)
    comment '一次性私钥下载凭据';
