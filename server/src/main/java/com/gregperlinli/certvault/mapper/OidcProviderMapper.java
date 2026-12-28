package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.OidcProvider;
import org.apache.ibatis.annotations.Mapper;

/**
 * Mapper of {@link OidcProvider}
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Mapper
public interface OidcProviderMapper extends BaseMapper<OidcProvider> {
}
