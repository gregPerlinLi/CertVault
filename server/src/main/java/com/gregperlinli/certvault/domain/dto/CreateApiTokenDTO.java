package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import tools.jackson.databind.JsonNode;

import java.util.Set;

/**
 * Create API Token DTO
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Schema(
        name = "Create API Token DTO",
        description = "Request to create an API token"
)
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Data
public class CreateApiTokenDTO {

    @Schema(name = "name", description = "Token name", example = "CI pipeline", requiredMode = Schema.RequiredMode.REQUIRED, type = "string")
    private String name;

    @Schema(name = "scopes", description = "Scopes: read, write, admin", example = "[\"read\"]", requiredMode = Schema.RequiredMode.REQUIRED)
    private Set<String> scopes;

    @Schema(name = "permissions", description = "Fine-grained permissions under the scopes. A scope without any of "
            + "its permissions keeps all of them; selecting some limits the token to those. Private key exports "
            + "(ssl:privkey, ca:privkey) must always be selected explicitly. See GET /api/v1/user/token/permissions.",
            example = "[\"ssl:read\", \"ssl:issue\", \"ssl:renew\"]", nullable = true)
    private Set<String> permissions;

    @Schema(name = "expiresAt", description = "Exact expiry time (ISO 8601), in the future and at most 3650 days "
            + "ahead. Takes precedence over expiresInDays.", example = "2027-06-30T18:00:00", type = "date-time", nullable = true)
    private String expiresAt;

    @Schema(name = "expiresInDays", description = "Lifetime in days, null or 0 for never", example = "90", type = "integer", nullable = true)
    private Integer expiresInDays;

    @ToString.Exclude
    @Schema(name = "password", description = "Account password, only needed for the ssl:privkey:unattended permission", nullable = true)
    private String password;

    @ToString.Exclude
    @Schema(name = "passkey", description = "Answer of a passkey, instead of the password", nullable = true)
    private JsonNode passkey;
}
