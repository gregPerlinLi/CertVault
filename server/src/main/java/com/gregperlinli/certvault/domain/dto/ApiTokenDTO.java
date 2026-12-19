package com.gregperlinli.certvault.domain.dto;

import com.gregperlinli.certvault.domain.entities.ApiToken;
import com.gregperlinli.certvault.security.TokenScope;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * API Token DTO
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Schema(
        name = "API Token DTO",
        description = "API token information (the token itself is never returned)"
)
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Data
public class ApiTokenDTO {

    @Schema(name = "uuid", description = "Token UUID", requiredMode = Schema.RequiredMode.REQUIRED, type = "string")
    private String uuid;

    @Schema(name = "owner", description = "Owner username", example = "gregPerlinLi", type = "string")
    private String owner;

    @Schema(name = "name", description = "Token name", example = "CI pipeline", requiredMode = Schema.RequiredMode.REQUIRED, type = "string")
    private String name;

    @Schema(name = "tokenPrefix", description = "First characters of the token, for identification", example = "cvt_AbCd", type = "string")
    private String tokenPrefix;

    @Schema(name = "scopes", description = "Scopes", example = "[\"read\", \"write\"]")
    private Set<String> scopes;

    @Schema(name = "permissions", description = "Fine-grained permissions; empty when the scopes alone decide", example = "[\"ssl:read\", \"ssl:issue\"]")
    private Set<String> permissions;

    @Schema(name = "expiresAt", description = "Expiry time, null for never", type = "date-time", nullable = true)
    private LocalDateTime expiresAt;

    @Schema(name = "lastUsedAt", description = "Last used time", type = "date-time", nullable = true)
    private LocalDateTime lastUsedAt;

    @Schema(name = "createdAt", description = "Created time", type = "date-time")
    private LocalDateTime createdAt;

    @Schema(name = "rotatedAt", description = "Last rotation of the token value, null when never rotated", type = "date-time", nullable = true)
    private LocalDateTime rotatedAt;

    @Schema(name = "revoked", description = "Whether the token is revoked", type = "boolean")
    private Boolean revoked;

    public ApiTokenDTO(ApiToken token, String owner) {
        this.uuid = token.getUuid();
        this.owner = owner;
        this.name = token.getName();
        this.tokenPrefix = token.getTokenPrefix();
        this.scopes = TokenScope.parse(token.getScopes());
        this.permissions = com.gregperlinli.certvault.security.TokenPermission.parse(token.getPermissions());
        this.expiresAt = token.getExpiresAt();
        this.lastUsedAt = token.getLastUsedAt();
        this.createdAt = token.getCreatedAt();
        this.rotatedAt = token.getRotatedAt();
        this.revoked = token.getRevoked();
    }
}
