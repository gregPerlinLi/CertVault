package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * An OAuth authorization with its current codes and tokens, stored as hashes only
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Getter
@Setter
@TableName("oauth_authorization")
public class OAuthAuthorization implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    @TableField("version")
    private Integer version;

    @TableField("client_ref")
    private String clientRef;

    @TableField("client_id")
    private String clientId;

    @TableField("client_name")
    private String clientName;

    @TableField("grant_type")
    private String grantType;

    @TableField("status")
    private String status;

    @TableField("uid")
    private Integer uid;

    @TableField("username")
    private String username;

    @TableField("resource_uri")
    private String resourceUri;

    @TableField("requested_scopes")
    private String requestedScopes;

    @TableField("scopes")
    private String scopes;

    @TableField("redirect_uri")
    private String redirectUri;

    @TableField("client_state")
    private String clientState;

    @TableField("code_challenge")
    private String codeChallenge;

    @TableField("request_ip")
    private String requestIp;

    @TableField("request_agent")
    private String requestAgent;

    @TableField("state_hash")
    private String stateHash;

    @TableField("code_hash")
    private String codeHash;

    @TableField("code_expires_at")
    private LocalDateTime codeExpiresAt;

    @TableField("code_used")
    private Boolean codeUsed;

    @TableField("device_code_hash")
    private String deviceCodeHash;

    @TableField("user_code_hash")
    private String userCodeHash;

    @TableField("last_polled_at")
    private LocalDateTime lastPolledAt;

    @TableField("access_hash")
    private String accessHash;

    @TableField("access_scopes")
    private String accessScopes;

    @TableField("access_issued_at")
    private LocalDateTime accessIssuedAt;

    @TableField("access_expires_at")
    private LocalDateTime accessExpiresAt;

    @TableField("refresh_hash")
    private String refreshHash;

    @TableField("refresh_issued_at")
    private LocalDateTime refreshIssuedAt;

    @TableField("refresh_expires_at")
    private LocalDateTime refreshExpiresAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("expires_at")
    private LocalDateTime expiresAt;

    @TableField("approved_at")
    private LocalDateTime approvedAt;

    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;
}
