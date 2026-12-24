package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * One certificate of a CA. A CA is a name and a key; several certificates can vouch for the same pair
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Data
@Accessors(chain = true)
@TableName("ca_certificate")
public class CaCertificate {

    @TableId(value = "uuid", type = IdType.INPUT)
    private String uuid;

    @TableField("ca_uuid")
    private String caUuid;

    @TableField("issuer_uuid")
    private String issuerUuid;

    @TableField("kind")
    private String kind;

    @TableField("cert")
    private String cert;

    @TableField("fingerprint")
    private String fingerprint;

    @TableField("serial_hex")
    private String serialHex;

    @TableField("not_before")
    private LocalDateTime notBefore;

    @TableField("not_after")
    private LocalDateTime notAfter;

    @TableField("is_current")
    private Boolean isCurrent;

    @TableField("published")
    private Boolean published;

    @TableField("created_by")
    private Integer createdBy;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
