package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * A group of a sign-in provider whose members are also members of a group here
 *
 * @author gregPerlinLi
 * @since 2026-12-31
 */
@Data
@Accessors(chain = true)
@TableName("user_group_mapping")
public class UserGroupMapping {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("group_id")
    private Long groupId;

    @TableField("provider")
    private String provider;

    /** Exactly as the provider sends it */
    @TableField("external_name")
    private String externalName;
}
