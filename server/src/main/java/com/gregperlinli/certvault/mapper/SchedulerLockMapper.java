package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.SchedulerLockRow;
import org.apache.ibatis.annotations.Mapper;

/**
 * Scheduled job locks
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Mapper
public interface SchedulerLockMapper extends BaseMapper<SchedulerLockRow> {
}
