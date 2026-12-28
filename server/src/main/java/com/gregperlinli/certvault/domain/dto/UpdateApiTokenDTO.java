package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import tools.jackson.databind.JsonNode;

import java.util.Set;

/**
 * Update API Token DTO: every field is optional, omitted fields keep their value
 *
 * @author gregPerlinLi
 * @since 2026-12-19
 */
@Schema(
        name = "Update API Token DTO",
        description = "Change an API token; omitted fields are kept. The token value does not change."
)
@AllArgsConstructor
@NoArgsConstructor
@Data
public class UpdateApiTokenDTO {

    @Schema(name = "name", description = "Token name", example = "CI pipeline", nullable = true)
    private String name;

    @Schema(name = "scopes", description = "Scopes: read, write, admin; given together with permissions", example = "[\"read\", \"write\"]", nullable = true)
    private Set<String> scopes;

    @Schema(name = "permissions", description = "Fine-grained permissions; replaces the current ones when scopes is given", example = "[\"ssl:issue\"]", nullable = true)
    private Set<String> permissions;

    @Schema(name = "expiresAt", description = "Exact expiry time (ISO 8601), in the future", example = "2027-06-30T18:00:00", type = "date-time", nullable = true)
    private String expiresAt;

    @Schema(name = "expiresInDays", description = "Lifetime in days from now; 0 for never. Ignored when expiresAt is given", example = "90", nullable = true)
    private Integer expiresInDays;

    @ToString.Exclude
    @Schema(name = "password", description = "Account password, only needed for the ssl:privkey:unattended permission", nullable = true)
    private String password;

    @ToString.Exclude
    @Schema(name = "passkey", description = "Answer of a passkey, instead of the password", nullable = true)
    private JsonNode passkey;
}
