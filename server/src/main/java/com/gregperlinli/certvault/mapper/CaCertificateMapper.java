package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.CaCertificate;
import org.apache.ibatis.annotations.Mapper;

/**
 * Mapper of {@link CaCertificate}
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Mapper
public interface CaCertificateMapper extends BaseMapper<CaCertificate> {
}
