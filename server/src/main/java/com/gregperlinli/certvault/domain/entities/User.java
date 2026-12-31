package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
/**
 * <p>
 * 用户
 * </p>
 *
 * @author gregPerlinLi
 * @since 2025-03-03
 */
@Getter
@Setter
@ToString
@TableName("user")
public class User implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * user_id
     */
    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    /**
     * 用户名
     */
    @TableField("username")
    private String username;

    /**
     * 显示名称
     */
    @TableField("display_name")
    private String displayName;

    /**
     * 邮箱
     */
    @TableField("email")
    private String email;

    /**
     * 邮箱是否由超级管理员或第三方登录确认；用户自行修改的邮箱未经确认
     */
    @TableField("email_confirmed")
    private Boolean emailConfirmed;

    /**
     * 密码
     */
    @TableField("password")
    private String password;

    /**
     * 生效角色：个人角色和所在群组授予的角色中最高的一个，由 GroupService 维护
     */
    @TableField("role")
    private Integer role;

    /**
     * 个人角色，空表示与生效角色相同
     */
    @TableField("own_role")
    private Integer ownRole;

    /**
     * 创建时间
     */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /**
     * 修改时间
     */
    @TableField("modified_at")
    private LocalDateTime modifiedAt;

    /**
     * 是否已被删除
     */
    @TableField("deleted")
    private Boolean deleted;
}
