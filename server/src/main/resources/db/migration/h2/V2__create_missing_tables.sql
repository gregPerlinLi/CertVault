-- Create every table, index and comment of the V1 baseline that is missing.
--
-- Databases created by older releases are baselined at V1 without running it, but may predate tables
-- that V1 contains (login_record, refresh_token, api_token, user_identity, audit_log, scheduler_lock...).
-- Every statement here is idempotent, so on a database created from V1 it changes nothing.

create table if not exists "ca"
(
    id           int auto_increment primary key,
    uuid         varchar(100)                               not null,
    algorithm    varchar(10) default 'RSA',
    key_size     int        default 2048,
    privkey      text                                       not null,
    cert         text                                       not null,
    parent_ca    varchar(100)                               null,
    allow_sub_ca boolean     default true                   null,
    owner        int                                        not null,
    comment      varchar(500)                               not null,
    available    boolean     default true                   not null,
    not_before   timestamp   default '1970-01-01 00:00:00'  not null,
    not_after    timestamp   default '1970-01-01 00:00:00'  not null,
    created_at   timestamp   default '1970-01-01 00:00:00'  null,
    modified_at  timestamp   default '1970-01-01 00:00:00'  null,
    deleted      boolean     default false                  not null,
    constraint ca_pk unique (uuid)
);

create table if not exists "ca_binding"
(
    id         int auto_increment primary key,
    ca_uuid    varchar(100)                               not null,
    uid        int                                        not null,
    created_at timestamp     default '1970-01-01 00:00:00' null,
    constraint ca_alloc_pk_2 unique (ca_uuid, uid)
);

create table if not exists "certificate"
(
    id          int auto_increment primary key,
    uuid        varchar(100)                               not null,
    algorithm   varchar(10) default 'RSA',
    key_size    int         default 2048,
    privkey     text                                       null,
    cert        text                                       not null,
    ca_uuid     varchar(100)                               null,
    owner       int                                        not null,
    not_before  timestamp    default '1970-01-01 00:00:00' not null,
    not_after   timestamp    default '1970-01-01 00:00:00' not null,
    created_at  timestamp    default '1970-01-01 00:00:00' null,
    modified_at timestamp    default '1970-01-01 00:00:00' null,
    comment     varchar(500)                               null,
    deleted     boolean      default false                 not null,
    constraint certificate_pk_2 unique (uuid)
);

create table if not exists "role"
(
    id        int auto_increment primary key,
    role_name varchar(50) null,
    constraint roles_pk_2 unique (role_name)
);

create table if not exists "role_binding"
(
    id          int auto_increment primary key,
    uid         int                                        not null,
    role_id     int                                        not null,
    created_at  timestamp default '1970-01-01 00:00:00'   null,
    constraint role_bindings_pk unique (uid, role_id)
);

create table if not exists "user"
(
    id           int auto_increment primary key,
    username     varchar(50)                               not null,
    display_name varchar(50)                               not null,
    email        varchar(50)                               not null,
    password     varchar(100)                              null,
    role         int        default 1                      null,
    created_at   timestamp   default '1970-01-01 00:00:00' null,
    modified_at  timestamp   default '1970-01-01 00:00:00' null,
    deleted      boolean     default false                 not null,
    constraint users_names unique (username)
);

create table if not exists "login_record"
(
    id          int auto_increment primary key,
    uuid        varchar(100)                               not null,
    uid         int                                        not null,
    ip          varchar(100)    default '0.0.0.0'          null,
    region      varchar(50)     default 'Unknown',
    province    varchar(50)     default 'Unknown',
    city        varchar(50)     default 'Unknown',
    browser     varchar(50)                                  null,
    os          varchar(50)                                  null,
    platform    varchar(50)                                  null,
    login_time  timestamp        default '1970-01-01 00:00:00' not null,
    online      boolean          default true                null,
    constraint login_record_pk unique (uuid)
);

create table if not exists "refresh_token"
(
    id          int auto_increment primary key,
    token_hash  varchar(100)                               not null,
    family      varchar(100)                               not null,
    uid         int                                        not null,
    expires_at  timestamp                                  not null,
    created_at  timestamp   default '1970-01-01 00:00:00'  not null,
    used_at     timestamp                                  null,
    revoked     boolean     default false                  not null,
    constraint refresh_token_hash_uk unique (token_hash)
);

create table if not exists "api_token"
(
    id           int auto_increment primary key,
    uuid         varchar(100)                              not null,
    uid          int                                       not null,
    name         varchar(100)                              not null,
    token_prefix varchar(20)                               not null,
    token_hash   varchar(100)                              not null,
    scopes       varchar(100)                              not null,
    expires_at   timestamp                                 null,
    last_used_at timestamp                                 null,
    created_at   timestamp   default '1970-01-01 00:00:00' not null,
    revoked      boolean     default false                 not null,
    constraint api_token_uuid_uk unique (uuid),
    constraint api_token_hash_uk unique (token_hash)
);

create table if not exists "user_identity"
(
    id          int auto_increment primary key,
    uid         int                                        not null,
    provider    varchar(50)                                not null,
    subject     varchar(255)                               not null,
    created_at  timestamp   default '1970-01-01 00:00:00'  not null,
    constraint user_identity_uk unique (provider, subject)
);

create table if not exists "audit_log"
(
    id             bigint auto_increment primary key,
    uuid           varchar(100)  not null,
    created_at     timestamp(3)  not null,
    category       varchar(20)   not null,
    action         varchar(40)   not null,
    risk           varchar(10)   not null,
    success        boolean       not null,
    code           int           null,
    message        varchar(255)  null,
    actor_uid      int           null,
    actor_username varchar(100)  null,
    actor_role     int           null,
    session_id     varchar(100)  null,
    api_token_uuid varchar(100)  null,
    api_token_name varchar(100)  null,
    client         varchar(10)   null,
    ip             varchar(100)  null,
    user_agent     varchar(500)  null,
    target_type    varchar(20)   null,
    target_id      varchar(100)  null,
    target_name    varchar(255)  null,
    subject_uid    int           null,
    detail         varchar(2000) null,
    constraint audit_log_uuid_uk unique (uuid)
);

create index if not exists audit_log_created_idx on "audit_log" (created_at);
create index if not exists audit_log_actor_idx on "audit_log" (actor_uid, created_at);
create index if not exists audit_log_subject_idx on "audit_log" (subject_uid, created_at);
create index if not exists audit_log_action_idx on "audit_log" (action, created_at);

create table if not exists "scheduler_lock"
(
    name        varchar(64)  not null primary key,
    locked_until timestamp(3) not null,
    locked_by   varchar(255) not null
);
