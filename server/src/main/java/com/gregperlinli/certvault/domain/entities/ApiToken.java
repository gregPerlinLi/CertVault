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
 * API 令牌
 * </p>
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Getter
@Setter
@ToString
@TableName("api_token")
public class ApiToken implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField("uuid")
    private String uuid;

    @TableField("uid")
    private Integer uid;

    @TableField("name")
    private String name;

    @TableField("token_prefix")
    private String tokenPrefix;

    @TableField("token_hash")
    private String tokenHash;

    @TableField("scopes")
    private String scopes;

    /**
     * Fine-grained permissions, comma separated; empty: the scopes alone decide
     */
    @TableField("permissions")
    private String permissions;

    @TableField("expires_at")
    private LocalDateTime expiresAt;

    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    /**
     * Last rotation of the token value, null when never rotated
     */
    @TableField("rotated_at")
    private LocalDateTime rotatedAt;

    @TableField("revoked")
    private Boolean revoked;
}
