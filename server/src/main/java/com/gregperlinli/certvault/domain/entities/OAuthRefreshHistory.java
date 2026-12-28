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
 * A refresh token that was already replaced; presenting it again means it leaked
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Getter
@Setter
@TableName("oauth_refresh_history")
public class OAuthRefreshHistory implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "token_hash", type = IdType.INPUT)
    private String tokenHash;

    @TableField("authorization_id")
    private String authorizationId;

    @TableField("used_at")
    private LocalDateTime usedAt;

    @TableField("expires_at")
    private LocalDateTime expiresAt;
}
