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
 * A private key export the CertVault CLI asked for, which the user approves or rejects in the web UI
 *
 * @author gregPerlinLi
 * @since 2026-12-28
 */
@Getter
@Setter
@ToString
@TableName("cli_request")
public class CliRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("uuid")
    private String uuid;

    /** Who asked, and the only user who may approve */
    @TableField("uid")
    private Integer uid;

    /** API token or OAuth authorization that asked, the only one that may collect the keys */
    @TableField("credential")
    private String credential;

    /** TOKEN or OAUTH */
    @TableField("sign_in")
    private String signIn;

    @TableField("sign_in_name")
    private String signInName;

    /** One-time X25519 key of the CLI process, Base64 */
    @TableField("public_key")
    private String publicKey;

    /** Comma separated */
    @TableField("cert_uuids")
    private String certUuids;

    @TableField("host_name")
    private String hostName;

    @TableField("client_version")
    private String clientVersion;

    @TableField("request_ip")
    private String requestIp;

    @TableField("status")
    private String status;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("expires_at")
    private LocalDateTime expiresAt;

    @TableField("decided_at")
    private LocalDateTime decidedAt;

    @TableField("collected_at")
    private LocalDateTime collectedAt;
}
