package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * The current signed CRL of a CA; every replica serves the same bytes
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("crl")
public class CrlRow {

    @TableId(value = "issuer_uuid", type = IdType.INPUT)
    private String issuerUuid;

    @TableField("crl_number")
    private Long crlNumber;

    @TableField("this_update")
    private LocalDateTime thisUpdate;

    @TableField("next_update")
    private LocalDateTime nextUpdate;

    @TableField("der")
    private byte[] der;

    @TableField("etag")
    private String etag;
}
