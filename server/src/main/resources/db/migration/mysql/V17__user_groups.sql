-- User groups that can grant a role to all members, and whose members can come from sign-in providers.
-- user.role is the role in effect: the highest of own_role and the roles of the groups.

alter table `user` add column own_role int null comment '个人角色；role 为生效角色，取个人角色和群组角色中最高的';
update `user` set own_role = role;

create table if not exists user_group
(
    id          bigint auto_increment comment 'ID'
        primary key,
    uuid        varchar(36)  not null comment '群组 UUID',
    name        varchar(300) not null comment '名称',
    description varchar(500) null comment '说明',
    role        int          null comment '授予成员的角色，空为不授予',
    created_at  datetime(3)  not null comment '创建时间',
    updated_at  datetime(3)  not null comment '修改时间',
    constraint user_group_uuid_uk
        unique (uuid),
    constraint user_group_name_uk
        unique (name)
)
    comment '用户群组';

create table if not exists user_group_mapping
(
    id            bigint auto_increment comment 'ID'
        primary key,
    group_id      bigint       not null comment '群组 ID',
    provider      varchar(50)  not null comment '第三方登录提供商标识',
    external_name varchar(255) character set utf8mb4 collate utf8mb4_bin not null comment '提供商中的群组名',
    constraint user_group_mapping_uk
        unique (group_id, provider, external_name),
    index user_group_mapping_provider_idx (provider, external_name)
)
    comment '群组与第三方群组的关联';

create table if not exists user_group_member
(
    id         bigint auto_increment comment 'ID'
        primary key,
    group_id   bigint      not null comment '群组 ID',
    uid        int         not null comment '用户 ID',
    mapping_id bigint      not null comment '由哪个关联同步而来，0 为手动添加',
    created_at datetime(3) not null comment '加入时间',
    constraint user_group_member_uk
        unique (group_id, uid, mapping_id),
    index user_group_member_uid_idx (uid),
    index user_group_member_mapping_idx (mapping_id)
)
    comment '群组成员';

alter table oidc_provider
    add column group_sync        tinyint(1)   not null default 0 comment '登录时是否同步群组',
    add column group_claim       varchar(200) not null default 'groups' comment '群组所在的字段',
    add column group_auto_create tinyint(1)   not null default 0 comment '是否自动创建未关联的群组';
