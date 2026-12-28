package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * A scheduled job lock, see {@link com.gregperlinli.certvault.utils.SchedulerLock}
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("scheduler_lock")
public class SchedulerLockRow {

    @TableId(value = "name", type = IdType.INPUT)
    private String name;

    @TableField("locked_until")
    private LocalDateTime lockedUntil;

    @TableField("locked_by")
    private String lockedBy;
}
