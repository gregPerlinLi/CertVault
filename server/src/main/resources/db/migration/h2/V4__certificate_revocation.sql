create table if not exists "cert_serial"
(
    id          bigint auto_increment primary key,
    issuer_uuid varchar(100) not null,
    serial_hex  varchar(64)  not null,
    target_type varchar(10)  not null,
    target_uuid varchar(100) not null,
    not_after   timestamp    not null,
    issued_at   timestamp(3) not null,
    constraint cert_serial_uk unique (issuer_uuid, serial_hex)
);
create index if not exists cert_serial_target_idx on "cert_serial" (target_type, target_uuid);

create table if not exists "revocation"
(
    id              bigint auto_increment primary key,
    issuer_uuid     varchar(100) not null,
    serial_hex      varchar(64)  not null,
    target_type     varchar(10)  not null,
    target_uuid     varchar(100) not null,
    reason          int          not null default 0,
    revoked_at      timestamp(3) not null,
    invalidity_date timestamp(3) null,
    not_after       timestamp    not null,
    revoked_by      int          null,
    constraint revocation_uk unique (issuer_uuid, serial_hex)
);
create index if not exists revocation_issuer_idx on "revocation" (issuer_uuid, not_after);
create index if not exists revocation_target_idx on "revocation" (target_type, target_uuid);

create table if not exists "crl"
(
    issuer_uuid varchar(100) not null primary key,
    crl_number  bigint       not null,
    this_update timestamp(3) not null,
    next_update timestamp(3) not null,
    der         varbinary    not null,
    etag        varchar(80)  not null
);
