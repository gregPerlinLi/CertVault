-- Settings changed in the web UI. They take precedence over environment variables; without a row the latter apply.

create table if not exists system_setting
(
    setting_key   varchar(100) not null,
    setting_value varchar(2000) not null,
    updated_by    varchar(100) null,
    updated_at    timestamp(3) not null,
    constraint system_setting_pk primary key (setting_key)
);
comment on table system_setting is '在网页中修改的系统配置，优先于环境变量';
comment on column system_setting.setting_key is '配置项';
comment on column system_setting.setting_value is '值';
comment on column system_setting.updated_by is '修改人';
comment on column system_setting.updated_at is '修改时间';
