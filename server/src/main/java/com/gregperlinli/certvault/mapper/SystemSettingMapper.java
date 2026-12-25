package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.SystemSetting;
import org.apache.ibatis.annotations.Mapper;

/**
 * Mapper of {@link SystemSetting}
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Mapper
public interface SystemSettingMapper extends BaseMapper<SystemSetting> {
}
