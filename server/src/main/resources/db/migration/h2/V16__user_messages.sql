-- Messages for users: requests to answer, expiry reminders, account and CA changes, announcements.
-- What is written about a CLI request is read from the request itself.

create table if not exists "user_message"
(
    id         bigint auto_increment primary key,
    uuid       varchar(36)  not null,
    uid        int          not null,
    kind       varchar(32)  not null,
    ref_id     varchar(100) null,
    data       text         null,
    dedupe_key varchar(160) null,
    created_at timestamp(3) not null,
    read_at    timestamp(3) null,
    constraint user_message_uuid_uk unique (uuid),
    constraint user_message_dedupe_uk unique (uid, dedupe_key)
);
create index if not exists user_message_uid_idx on "user_message" (uid, created_at);
create index if not exists user_message_ref_idx on "user_message" (ref_id);
create index if not exists user_message_created_idx on "user_message" (created_at);

insert into "user_message" (uuid, uid, kind, ref_id, created_at, read_at)
select uuid, uid, 'CLI_REQUEST', uuid, created_at, created_at from "cli_request";
