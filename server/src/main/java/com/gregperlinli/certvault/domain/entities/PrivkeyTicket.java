package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * A one-time link to download the private key of an SSL certificate, handed to AI clients instead of the key
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Getter
@Setter
@ToString
@TableName("privkey_ticket")
public class PrivkeyTicket implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** SHA-256 of the ticket; the ticket itself is only in the link */
    @TableField("ticket_hash")
    private String ticketHash;

    @TableField("cert_uuid")
    private String certUuid;

    /** The only user who may redeem it */
    @TableField("uid")
    private Integer uid;

    @TableField("api_token_uuid")
    private String apiTokenUuid;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("expires_at")
    private LocalDateTime expiresAt;

    @TableField("used_at")
    private LocalDateTime usedAt;
}
