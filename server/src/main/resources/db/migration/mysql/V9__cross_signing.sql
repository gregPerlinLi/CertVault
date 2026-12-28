-- Cross-signing: every certificate a CA has (its own, earlier versions, and ones other CAs on this platform signed
-- for the same name and key), and requests to the owner of the other CA.

create table if not exists ca_certificate
(
    uuid          varchar(100) not null comment 'UUID',
    ca_uuid       varchar(100) not null comment '证书所属的 CA',
    issuer_uuid   varchar(100) null comment '签发 CA，平台外签发时为空',
    kind          varchar(10) not null comment 'SELF / PARENT / EXTERNAL / CROSS',
    cert          text not null comment '证书（Base64 编码的 PEM）',
    fingerprint   varchar(64) not null comment 'DER 的 SHA-256',
    serial_hex    varchar(64) not null comment '序列号',
    not_before    datetime not null comment '生效时间',
    not_after     datetime not null comment '到期时间',
    is_current    tinyint(1) not null default 0 comment '是否为 ca.cert 中的当前证书',
    published     tinyint(1) not null default 1 comment '交叉证书是否用于导出的证书链',
    created_by    int null comment '签发人',
    created_at    datetime(3) not null comment '记录时间',
    constraint ca_certificate_pk primary key (uuid),
    constraint ca_certificate_fp_uk unique (ca_uuid, fingerprint),
    index ca_certificate_issuer_idx (issuer_uuid)
) comment 'CA 的全部证书';

create table if not exists ca_cross_request
(
    uuid          varchar(100) not null comment 'UUID',
    subject_uuid  varchar(100) not null comment '被签发的 CA',
    issuer_uuid   varchar(100) not null comment '签发 CA',
    expiry_days   int not null comment '有效期（天）',
    renewal       tinyint(1) not null default 0 comment '是否替换现有的交叉证书',
    note          varchar(500) null comment '申请说明',
    status        varchar(10) not null comment 'PENDING / APPROVED / REJECTED / CANCELLED / USED',
    requested_by  int not null comment '申请人',
    created_at    datetime(3) not null comment '申请时间',
    expires_at    datetime(3) not null comment '失效时间',
    decided_by    int null comment '处理人',
    decided_at    datetime(3) null comment '处理时间',
    decision_note varchar(500) null comment '处理说明',
    constraint ca_cross_request_pk primary key (uuid),
    index ca_cross_request_subject_idx (subject_uuid),
    index ca_cross_request_issuer_idx (issuer_uuid),
    index ca_cross_request_requester_idx (requested_by)
) comment '交叉签发申请';
