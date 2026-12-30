-- Messages for users: requests to answer, expiry reminders, account and CA changes, announcements.
-- What is written about a CLI request is read from the request itself.

create table if not exists user_message
(
    id         bigint auto_increment comment 'ID'
        primary key,
    uuid       varchar(36)  not null comment '消息 UUID',
    uid        int          not null comment '收件用户 ID',
    kind       varchar(32)  not null comment '消息类型',
    ref_id     varchar(100) null comment '相关对象：请求、证书、CA、令牌或公告',
    data       text         null comment '消息内容参数（JSON）',
    dedupe_key varchar(160) null comment '避免重复提醒',
    created_at datetime(3)  not null comment '创建时间',
    read_at    datetime(3)  null comment '已读时间',
    constraint user_message_uuid_uk
        unique (uuid),
    constraint user_message_dedupe_uk
        unique (uid, dedupe_key),
    index user_message_uid_idx (uid, created_at),
    index user_message_ref_idx (ref_id),
    index user_message_created_idx (created_at)
)
    comment '用户消息';

insert into user_message (uuid, uid, kind, ref_id, created_at, read_at)
select uuid, uid, 'CLI_REQUEST', uuid, created_at, created_at from cli_request;
