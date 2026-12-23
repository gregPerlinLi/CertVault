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
 * A registered OAuth client: dynamic registration (DCR) or a cached metadata document (CIMD)
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Getter
@Setter
@TableName("oauth_client")
public class OAuthClient implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.INPUT)
    private String id;

    @TableField("client_id")
    private String clientId;

    @TableField("kind")
    private String kind;

    @TableField("client_name")
    private String clientName;

    @TableField("client_uri")
    private String clientUri;

    @TableField("redirect_uris")
    private String redirectUris;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("expires_at")
    private LocalDateTime expiresAt;
}
