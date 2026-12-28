package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * Serial number of an issued certificate, kept for every version (renewal replaces the stored PEM)
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Data
@Accessors(chain = true)
@NoArgsConstructor
@AllArgsConstructor
@TableName("cert_serial")
public class CertSerial {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** Issuing CA; for a self-signed root, the root itself */
    @TableField("issuer_uuid")
    private String issuerUuid;

    /** Lowercase hex without leading zeros */
    @TableField("serial_hex")
    private String serialHex;

    /** SSL or CA */
    @TableField("target_type")
    private String targetType;

    @TableField("target_uuid")
    private String targetUuid;

    @TableField("not_after")
    private LocalDateTime notAfter;

    @TableField("issued_at")
    private LocalDateTime issuedAt;
}
