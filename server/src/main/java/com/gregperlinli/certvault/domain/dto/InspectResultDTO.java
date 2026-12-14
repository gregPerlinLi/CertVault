package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Result of the auto-detecting inspector: exactly one of the payloads is set
 *
 * @author gregPerlinLi
 */
@Schema(name = "Inspect Result DTO", description = "Detected input type with the matching analysis")
@AllArgsConstructor
@NoArgsConstructor
@Data
public class InspectResultDTO {

    @Schema(description = "CERTIFICATE, CHAIN or PRIVATE_KEY", example = "CHAIN", requiredMode = Schema.RequiredMode.REQUIRED)
    private String type;

    @Schema(description = "Set when type is CERTIFICATE")
    private CertificateDetailsDTO certificate;

    @Schema(description = "Set when type is CHAIN")
    private CertChainDTO chain;

    @Schema(description = "Set when type is PRIVATE_KEY")
    private PrivkeyDetailsDTO privateKey;
}
