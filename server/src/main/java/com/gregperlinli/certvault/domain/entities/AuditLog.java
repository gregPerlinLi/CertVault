package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 操作审计日志（只追加）
 * </p>
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Getter
@Setter
@ToString
@TableName("audit_log")
public class AuditLog implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("uuid")
    private String uuid;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("category")
    private String category;

    @TableField("action")
    private String action;

    @TableField("risk")
    private String risk;

    @TableField("success")
    private Boolean success;

    @TableField("code")
    private Integer code;

    @TableField("message")
    private String message;

    @TableField("actor_uid")
    private Integer actorUid;

    @TableField("actor_username")
    private String actorUsername;

    @TableField("actor_role")
    private Integer actorRole;

    @TableField("session_id")
    private String sessionId;

    @TableField("api_token_uuid")
    private String apiTokenUuid;

    @TableField("api_token_name")
    private String apiTokenName;

    @TableField("client")
    private String client;

    /**
     * Client name: the MCP client, or the User-Agent of other API token requests
     */
    @TableField("client_name")
    private String clientName;

    @TableField("ip")
    private String ip;

    @TableField("user_agent")
    private String userAgent;

    @TableField("target_type")
    private String targetType;

    @TableField("target_id")
    private String targetId;

    @TableField("target_name")
    private String targetName;

    @TableField("subject_uid")
    private Integer subjectUid;

    /**
     * JSON object
     */
    @TableField("detail")
    private String detail;

}
