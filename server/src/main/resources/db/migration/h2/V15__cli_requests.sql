-- Private key exports asked for by the CertVault CLI and approved by the user in the web UI. No key is stored here:
-- it is encrypted for the public key of the request when the CLI collects it.

create table if not exists "cli_request"
(
    id             bigint auto_increment primary key,
    uuid           varchar(36)   not null,
    uid            int           not null,
    credential     varchar(150)  not null,
    sign_in        varchar(10)   not null,
    sign_in_name   varchar(128)  null,
    public_key     varchar(64)   not null,
    cert_uuids     varchar(1000) not null,
    host_name      varchar(128)  null,
    client_version varchar(64)   null,
    request_ip     varchar(64)   null,
    status         varchar(16)   not null,
    created_at     timestamp(3)  not null,
    expires_at     timestamp(3)  not null,
    decided_at     timestamp(3)  null,
    collected_at   timestamp(3)  null,
    constraint cli_request_uuid_uk unique (uuid)
);
create index if not exists cli_request_uid_idx on "cli_request" (uid, created_at);
create index if not exists cli_request_created_idx on "cli_request" (created_at);
