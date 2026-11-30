package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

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

    @Schema(name = "expiresInDays", description = "Lifetime in days, null or 0 for never", example = "90", type = "integer", nullable = true)
    private Integer expiresInDays;
}
