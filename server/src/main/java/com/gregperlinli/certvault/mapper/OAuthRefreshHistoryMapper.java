package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.OAuthRefreshHistory;

/**
 * A refresh token that was already replaced; presenting it again means it leaked
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
public interface OAuthRefreshHistoryMapper extends BaseMapper<OAuthRefreshHistory> {

}
