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
 * 外部身份绑定
 * </p>
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Getter
@Setter
@ToString
@TableName("user_identity")
public class UserIdentity implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField("uid")
    private Integer uid;

    @TableField("provider")
    private String provider;

    @TableField("subject")
    private String subject;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
