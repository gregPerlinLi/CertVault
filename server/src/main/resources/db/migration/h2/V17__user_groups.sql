-- User groups that can grant a role to all members, and whose members can come from sign-in providers.
-- "user".role is the role in effect: the highest of own_role and the roles of the groups.

alter table "user" add column if not exists own_role int null;
update "user" set own_role = role;

create table if not exists "user_group"
(
    id          bigint auto_increment primary key,
    uuid        varchar(36)  not null,
    name        varchar(300) not null,
    description varchar(500) null,
    role        int          null,
    created_at  timestamp(3) not null,
    updated_at  timestamp(3) not null,
    constraint user_group_uuid_uk unique (uuid),
    constraint user_group_name_uk unique (name)
);

create table if not exists "user_group_mapping"
(
    id            bigint auto_increment primary key,
    group_id      bigint       not null,
    provider      varchar(50)  not null,
    external_name varchar(255) not null,
    constraint user_group_mapping_uk unique (group_id, provider, external_name)
);
create index if not exists user_group_mapping_provider_idx on "user_group_mapping" (provider, external_name);

create table if not exists "user_group_member"
(
    id         bigint auto_increment primary key,
    group_id   bigint       not null,
    uid        int          not null,
    mapping_id bigint       not null,
    created_at timestamp(3) not null,
    constraint user_group_member_uk unique (group_id, uid, mapping_id)
);
create index if not exists user_group_member_uid_idx on "user_group_member" (uid);
create index if not exists user_group_member_mapping_idx on "user_group_member" (mapping_id);

alter table "oidc_provider" add column if not exists group_sync boolean default false not null;
alter table "oidc_provider" add column if not exists group_claim varchar(200) default 'groups' not null;
alter table "oidc_provider" add column if not exists group_auto_create boolean default false not null;
