package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.OAuthClient;

/**
 * A registered OAuth client: dynamic registration (DCR) or a cached metadata document (CIMD)
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
public interface OAuthClientMapper extends BaseMapper<OAuthClient> {

}
