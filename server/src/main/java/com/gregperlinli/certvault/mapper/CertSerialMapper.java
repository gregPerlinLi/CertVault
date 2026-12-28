package com.gregperlinli.certvault.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.CertSerial;
import org.apache.ibatis.annotations.Mapper;

/**
 * Mapper of {@link CertSerial}
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Mapper
public interface CertSerialMapper extends BaseMapper<CertSerial> {
}
