package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * Why a user is in a group; one can be a member for several reasons
 *
 * @author gregPerlinLi
 * @since 2026-12-31
 */
@Data
@Accessors(chain = true)
@TableName("user_group_member")
public class UserGroupMember {

    /** {@link #mappingId} of members added here */
    public static final long MANUAL = 0;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("group_id")
    private Long groupId;

    @TableField("uid")
    private Integer uid;

    /** The {@link UserGroupMapping} the membership comes from, or {@link #MANUAL} */
    @TableField("mapping_id")
    private Long mappingId;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
