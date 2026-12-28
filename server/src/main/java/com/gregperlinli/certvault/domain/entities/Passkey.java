package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * A passkey (WebAuthn credential) of a user
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Data
@TableName("passkey")
public class Passkey {

    @TableId(value = "uuid", type = IdType.INPUT)
    private String uuid;

    @TableField("uid")
    private Integer uid;

    @TableField("name")
    private String name;

    /** SHA-256 of the credential id, which is too long for an index */
    @TableField("credential_hash")
    private String credentialHash;

    /** Base64URL */
    @TableField("credential_id")
    private String credentialId;

    /** AAGUID, credential id and public key as sent by the authenticator, Base64URL */
    @TableField("credential_data")
    private String credentialData;

    /** Opaque WebAuthn user handle, Base64URL */
    @TableField("user_handle")
    private String userHandle;

    @TableField("aaguid")
    private String aaguid;

    /** Comma separated */
    @TableField("transports")
    private String transports;

    @TableField("sign_count")
    private Long signCount;

    @TableField("backup_eligible")
    private Boolean backupEligible;

    @TableField("backed_up")
    private Boolean backedUp;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;
}
