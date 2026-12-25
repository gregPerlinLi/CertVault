package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * Passkey DTO
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Schema(name = "Passkey DTO", description = "A passkey of the current user")
public record PasskeyDTO(
        @Schema(description = "Passkey UUID") String uuid,
        @Schema(description = "Name", example = "iCloud Keychain") String name,
        @Schema(description = "Credential ID (Base64URL)") String credentialId,
        @Schema(description = "Where it is stored, null when unknown", example = "iCloud Keychain") String provider,
        @Schema(description = "Whether it is synced between devices") boolean synced,
        @Schema(description = "Creation time") LocalDateTime createdAt,
        @Schema(description = "Last use, null when never used") LocalDateTime lastUsedAt) {
}
