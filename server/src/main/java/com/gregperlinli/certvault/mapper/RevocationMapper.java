package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.Revocation;
import org.apache.ibatis.annotations.Mapper;

/**
 * Mapper of {@link Revocation}
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Mapper
public interface RevocationMapper extends BaseMapper<Revocation> {
}
