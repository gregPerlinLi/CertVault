package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import tools.jackson.databind.JsonNode;

/**
 * Rotate API Token DTO: both fields optional
 *
 * @author gregPerlinLi
 * @since 2026-12-19
 */
@Schema(
        name = "Rotate API Token DTO",
        description = "Replace the token value. Without a new lifetime, the expiry is reset to the token's original duration."
)
@AllArgsConstructor
@NoArgsConstructor
@Data
public class RotateApiTokenDTO {

    @Schema(name = "expiresAt", description = "New exact expiry time (ISO 8601)", type = "date-time", nullable = true)
    private String expiresAt;

    @Schema(name = "expiresInDays", description = "New lifetime in days from now, 0 for never", example = "90", nullable = true)
    private Integer expiresInDays;

    @ToString.Exclude
    @Schema(name = "password", description = "Account password, only needed for the ssl:privkey:unattended permission", nullable = true)
    private String password;

    @ToString.Exclude
    @Schema(name = "passkey", description = "Answer of a passkey, instead of the password", nullable = true)
    private JsonNode passkey;
}
