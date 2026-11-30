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
 * 刷新令牌
 * </p>
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Getter
@Setter
@ToString
@TableName("refresh_token")
public class RefreshToken implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField("token_hash")
    private String tokenHash;

    @TableField("family")
    private String family;

    @TableField("uid")
    private Integer uid;

    @TableField("expires_at")
    private LocalDateTime expiresAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("used_at")
    private LocalDateTime usedAt;

    @TableField("revoked")
    private Boolean revoked;
}
