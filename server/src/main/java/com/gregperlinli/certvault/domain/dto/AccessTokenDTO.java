package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

/**
 * Access Token DTO
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Schema(
        name = "Access Token DTO",
        description = "Access token issued on login / refresh. The refresh token is set as an HttpOnly cookie."
)
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Data
public class AccessTokenDTO {

    @Schema(name = "accessToken", description = "JWT access token, send as 'Authorization: Bearer <token>'", requiredMode = Schema.RequiredMode.REQUIRED, type = "string")
    private String accessToken;

    @Schema(name = "tokenType", description = "Token type", example = "Bearer", requiredMode = Schema.RequiredMode.REQUIRED, type = "string")
    private String tokenType = "Bearer";

    @Schema(name = "expiresIn", description = "Access token lifetime in seconds", example = "900", requiredMode = Schema.RequiredMode.REQUIRED, type = "integer")
    private Long expiresIn;

    @Schema(name = "profile", description = "User profile", requiredMode = Schema.RequiredMode.REQUIRED)
    private UserProfileDTO profile;

    public AccessTokenDTO(String accessToken, Long expiresIn, UserProfileDTO profile) {
        this.accessToken = accessToken;
        this.expiresIn = expiresIn;
        this.profile = profile;
    }
}
