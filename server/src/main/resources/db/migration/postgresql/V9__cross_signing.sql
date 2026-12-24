-- Cross-signing: every certificate a CA has (its own, earlier versions, and ones other CAs on this platform signed
-- for the same name and key), and requests to the owner of the other CA.

create table if not exists ca_certificate
(
    uuid          varchar(100) not null,
    ca_uuid       varchar(100) not null,
    issuer_uuid   varchar(100) null,
    kind          varchar(10) not null,
    cert          text not null,
    fingerprint   varchar(64) not null,
    serial_hex    varchar(64) not null,
    not_before    timestamp not null,
    not_after     timestamp not null,
    is_current    boolean not null default false,
    published     boolean not null default true,
    created_by    int null,
    created_at    timestamp(3) not null,
    constraint ca_certificate_pk primary key (uuid),
    constraint ca_certificate_fp_uk unique (ca_uuid, fingerprint)
);
create index if not exists ca_certificate_issuer_idx on ca_certificate (issuer_uuid);
comment on table ca_certificate is 'CA 的全部证书';
comment on column ca_certificate.uuid is 'UUID';
comment on column ca_certificate.ca_uuid is '证书所属的 CA';
comment on column ca_certificate.issuer_uuid is '签发 CA，平台外签发时为空';
comment on column ca_certificate.kind is 'SELF / PARENT / EXTERNAL / CROSS';
comment on column ca_certificate.cert is '证书（Base64 编码的 PEM）';
comment on column ca_certificate.fingerprint is 'DER 的 SHA-256';
comment on column ca_certificate.serial_hex is '序列号';
comment on column ca_certificate.not_before is '生效时间';
comment on column ca_certificate.not_after is '到期时间';
comment on column ca_certificate.is_current is '是否为 ca.cert 中的当前证书';
comment on column ca_certificate.published is '交叉证书是否用于导出的证书链';
comment on column ca_certificate.created_by is '签发人';
comment on column ca_certificate.created_at is '记录时间';

create table if not exists ca_cross_request
(
    uuid          varchar(100) not null,
    subject_uuid  varchar(100) not null,
    issuer_uuid   varchar(100) not null,
    expiry_days   int not null,
    renewal       boolean not null default false,
    note          varchar(500) null,
    status        varchar(10) not null,
    requested_by  int not null,
    created_at    timestamp(3) not null,
    expires_at    timestamp(3) not null,
    decided_by    int null,
    decided_at    timestamp(3) null,
    decision_note varchar(500) null,
    constraint ca_cross_request_pk primary key (uuid)
);
create index if not exists ca_cross_request_subject_idx on ca_cross_request (subject_uuid);
create index if not exists ca_cross_request_issuer_idx on ca_cross_request (issuer_uuid);
create index if not exists ca_cross_request_requester_idx on ca_cross_request (requested_by);
comment on table ca_cross_request is '交叉签发申请';
comment on column ca_cross_request.uuid is 'UUID';
comment on column ca_cross_request.subject_uuid is '被签发的 CA';
comment on column ca_cross_request.issuer_uuid is '签发 CA';
comment on column ca_cross_request.expiry_days is '有效期（天）';
comment on column ca_cross_request.renewal is '是否替换现有的交叉证书';
comment on column ca_cross_request.note is '申请说明';
comment on column ca_cross_request.status is 'PENDING / APPROVED / REJECTED / CANCELLED / USED';
comment on column ca_cross_request.requested_by is '申请人';
comment on column ca_cross_request.created_at is '申请时间';
comment on column ca_cross_request.expires_at is '失效时间';
comment on column ca_cross_request.decided_by is '处理人';
comment on column ca_cross_request.decided_at is '处理时间';
comment on column ca_cross_request.decision_note is '处理说明';
