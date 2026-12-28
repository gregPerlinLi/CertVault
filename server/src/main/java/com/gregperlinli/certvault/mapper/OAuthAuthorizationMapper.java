package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.OAuthAuthorization;

/**
 * An OAuth authorization with its current codes and tokens, stored as hashes only
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
public interface OAuthAuthorizationMapper extends BaseMapper<OAuthAuthorization> {

}
