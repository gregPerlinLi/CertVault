-- Certificate revocation: serial numbers of every certificate ever issued (including versions replaced by
-- renewal), revocations, and the current signed CRL of each CA.

create table if not exists cert_serial
(
    id          bigint auto_increment comment 'ID' primary key,
    issuer_uuid varchar(100) not null comment '签发 CA 的 UUID（自签根为自身）',
    serial_hex  varchar(64)  not null comment '序列号（小写十六进制，无前导零）',
    target_type varchar(10)  not null comment 'SSL 或 CA',
    target_uuid varchar(100) not null comment '证书或 CA 的 UUID',
    not_after   datetime     not null comment '该版本的到期时间',
    issued_at   datetime(3)  not null comment '记录时间',
    constraint cert_serial_uk unique (issuer_uuid, serial_hex),
    index cert_serial_target_idx (target_type, target_uuid)
) comment '已签发证书的序列号（含续期前的历史版本）';

create table if not exists revocation
(
    id              bigint auto_increment comment 'ID' primary key,
    issuer_uuid     varchar(100) not null comment '签发 CA 的 UUID',
    serial_hex      varchar(64)  not null comment '序列号',
    target_type     varchar(10)  not null comment 'SSL 或 CA',
    target_uuid     varchar(100) not null comment '证书或 CA 的 UUID',
    reason          int          not null default 0 comment 'RFC 5280 CRLReason',
    revoked_at      datetime(3)  not null comment '吊销时间',
    invalidity_date datetime(3)  null comment '私钥泄露的时间（可选）',
    not_after       datetime     not null comment '证书到期时间，过期后从 CRL 移除',
    revoked_by      int          null comment '操作用户 ID',
    constraint revocation_uk unique (issuer_uuid, serial_hex),
    index revocation_issuer_idx (issuer_uuid, not_after),
    index revocation_target_idx (target_type, target_uuid)
) comment '证书吊销记录';

create table if not exists crl
(
    issuer_uuid varchar(100) not null comment 'CA UUID' primary key,
    crl_number  bigint       not null comment 'CRL 序号，严格递增',
    this_update datetime(3)  not null comment '签发时间',
    next_update datetime(3)  not null comment '下次更新时间',
    der         mediumblob   not null comment 'DER 编码的 CRL',
    etag        varchar(80)  not null comment 'DER 的 SHA-256'
) comment '各 CA 当前的 CRL';
