package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * A request to cross-sign two CAs of which the requester owns only one
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Data
@Accessors(chain = true)
@TableName("ca_cross_request")
public class CaCrossRequest {

    @TableId(value = "uuid", type = IdType.INPUT)
    private String uuid;

    @TableField("subject_uuid")
    private String subjectUuid;

    @TableField("issuer_uuid")
    private String issuerUuid;

    @TableField("expiry_days")
    private Integer expiryDays;

    @TableField("renewal")
    private Boolean renewal;

    @TableField("note")
    private String note;

    @TableField("status")
    private String status;

    @TableField("requested_by")
    private Integer requestedBy;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("expires_at")
    private LocalDateTime expiresAt;

    @TableField("decided_by")
    private Integer decidedBy;

    @TableField("decided_at")
    private LocalDateTime decidedAt;

    @TableField("decision_note")
    private String decisionNote;
}
