package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import tools.jackson.databind.JsonNode;

/**
 * Update User Profile DTO
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code UpdateProfileDTO}
 * @date 2025/3/10 20:23
 */
@Schema(
        name = "Update User Profile DTO",
        description = "Data transfer object for updating user profile information"
)
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Data
public class UpdateUserProfileDTO {

    /**
     * Display name
     */
    @Schema(
            name = "displayName",
            description = "Display name of the user",
            example = "John Doe",
            requiredMode = Schema.RequiredMode.REQUIRED,
            type = "string"
    )
    private String displayName;

    /**
     * Email
     */
    @Schema(
            name = "email",
            description = "Email of the user",
            example = "john.doe@example.com",
            requiredMode = Schema.RequiredMode.REQUIRED,
            type = "string"
    )
    private String email;

    /**
     * Old password
     */
    @Schema(
            name = "oldPassword",
            description = "Old password of the user",
            example = "oldPass123",
            requiredMode = Schema.RequiredMode.REQUIRED,
            type = "String"
    )
    private String oldPassword;

    /**
     * New password
     */
    @Schema(
            name = "newPassword",
            description = "New password of the user",
            example = "newPass456",
            requiredMode = Schema.RequiredMode.REQUIRED,
            type = "String"
    )
    private String newPassword;

    /**
     * Answer of a passkey, instead of the old password
     */
    @Schema(
            name = "passkey",
            description = "Answer of a passkey (AuthenticationResponseJSON), instead of the old password",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED,
            type = "object"
    )
    private JsonNode passkey;

    /**
     * Remove all passkeys of the user (superadmin only)
     */
    @Schema(
            name = "removePasskeys",
            description = "Remove all passkeys of the user. Only for superadmins, ignored for the own profile",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED,
            type = "boolean"
    )
    private Boolean removePasskeys;

    /**
     * Revoke all API tokens and authorized applications of the user (superadmin only)
     */
    @Schema(
            name = "revokeTokens",
            description = "Revoke all API tokens and authorized applications of the user. Only for superadmins, ignored for the own profile",
            example = "false",
            requiredMode = Schema.RequiredMode.NOT_REQUIRED,
            type = "boolean"
    )
    private Boolean revokeTokens;

}
