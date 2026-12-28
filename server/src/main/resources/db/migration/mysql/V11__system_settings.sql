-- Settings changed in the web UI. They take precedence over environment variables; without a row the latter apply.

create table if not exists system_setting
(
    setting_key   varchar(100) not null comment '配置项',
    setting_value varchar(2000) not null comment '值',
    updated_by    varchar(100) null comment '修改人',
    updated_at    datetime(3) not null comment '修改时间',
    constraint system_setting_pk primary key (setting_key)
) comment '在网页中修改的系统配置，优先于环境变量';
