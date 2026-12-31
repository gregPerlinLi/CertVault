package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * A group of users
 *
 * @author gregPerlinLi
 * @since 2026-12-31
 */
@Data
@Accessors(chain = true)
@TableName("user_group")
public class UserGroup {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("uuid")
    private String uuid;

    @TableField("name")
    private String name;

    @TableField("description")
    private String description;

    /** Granted to every member, null for none */
    @TableField("role")
    private Integer role;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
