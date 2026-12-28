package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * An OIDC / OAuth2 sign-in provider managed in the web UI. Fields without a value are empty, not null.
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Data
@TableName("oidc_provider")
public class OidcProvider {

    @TableId(value = "provider_id", type = IdType.INPUT)
    private String providerId;

    @TableField("name")
    private String name;

    @TableField("logo")
    @ToString.Exclude
    private String logo;

    @TableField("enabled")
    private Boolean enabled;

    @TableField("client_id")
    private String clientId;

    /** Encrypted */
    @TableField("client_secret")
    @ToString.Exclude
    private String clientSecret;

    /** Comma separated */
    @TableField("scopes")
    private String scopes;

    /** client_secret_basic or client_secret_post */
    @TableField("auth_method")
    private String authMethod;

    @TableField("issuer")
    private String issuer;

    @TableField("authorization_uri")
    private String authorizationUri;

    @TableField("token_uri")
    private String tokenUri;

    @TableField("user_info_uri")
    private String userInfoUri;

    @TableField("jwk_set_uri")
    private String jwkSetUri;

    @TableField("user_name_attribute")
    private String userNameAttribute;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_by")
    private String updatedBy;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
