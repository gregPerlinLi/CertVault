-- Settings changed in the web UI. They take precedence over environment variables; without a row the latter apply.

create table if not exists "system_setting"
(
    setting_key   varchar(100) not null,
    setting_value varchar(2000) not null,
    updated_by    varchar(100) null,
    updated_at    timestamp(3) not null,
    constraint system_setting_pk primary key (setting_key)
);
