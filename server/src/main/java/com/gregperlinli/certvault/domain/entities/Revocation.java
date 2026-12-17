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
 * A revoked certificate serial number
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Data
@Accessors(chain = true)
@NoArgsConstructor
@AllArgsConstructor
@TableName("revocation")
public class Revocation {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("issuer_uuid")
    private String issuerUuid;

    @TableField("serial_hex")
    private String serialHex;

    @TableField("target_type")
    private String targetType;

    @TableField("target_uuid")
    private String targetUuid;

    /** RFC 5280 CRLReason code */
    @TableField("reason")
    private Integer reason;

    @TableField("revoked_at")
    private LocalDateTime revokedAt;

    @TableField("invalidity_date")
    private LocalDateTime invalidityDate;

    @TableField("not_after")
    private LocalDateTime notAfter;

    @TableField("revoked_by")
    private Integer revokedBy;
}
