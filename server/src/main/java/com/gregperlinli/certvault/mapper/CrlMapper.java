package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.CrlRow;
import org.apache.ibatis.annotations.Mapper;

/**
 * Mapper of {@link CrlRow}
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Mapper
public interface CrlMapper extends BaseMapper<CrlRow> {
}
