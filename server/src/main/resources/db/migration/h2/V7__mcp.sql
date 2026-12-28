-- MCP (Model Context Protocol): the name of the client an audited request came from (the MCP client, or the
-- User-Agent), and one-time private key download links. audit_log.client gains the value MCP.

ALTER TABLE "audit_log" ADD COLUMN IF NOT EXISTS client_name varchar(128) null;

create table if not exists "privkey_ticket"
(
    id             bigint auto_increment primary key,
    ticket_hash    varchar(64)  not null,
    cert_uuid      varchar(100) not null,
    uid            int          not null,
    api_token_uuid varchar(100) null,
    created_at     timestamp(3) not null,
    expires_at     timestamp(3) not null,
    used_at        timestamp(3) null,
    constraint privkey_ticket_hash_uk unique (ticket_hash)
);
create index if not exists privkey_ticket_expires_idx on "privkey_ticket" (expires_at);
