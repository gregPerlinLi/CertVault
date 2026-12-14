package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Certificate chain analysis result
 *
 * @author gregPerlinLi
 */
@Schema(
        name = "Certificate Chain DTO",
        description = "Certificates ordered from the leaf to the root, linked by signature"
)
@AllArgsConstructor
@NoArgsConstructor
@Data
public class CertChainDTO {

    @Schema(description = "COMPLETE: ends in a self-signed root and every signature verifies; "
            + "INCOMPLETE: the issuer of the last certificate is missing; "
            + "BROKEN: a signature does not verify against its issuer",
            example = "COMPLETE", requiredMode = Schema.RequiredMode.REQUIRED)
    private String status;

    @Schema(description = "Number of duplicate certificates that were ignored", example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer duplicates;

    @Schema(description = "Chain from the leaf (first) to the root (last)", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<ChainCert> chain;

    @Schema(description = "Certificates in the input that are not part of the chain",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private List<ChainCert> unrelated;

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class ChainCert {

        @Schema(description = "Position in the input (0-based)", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
        private Integer inputIndex;

        @Schema(description = "Basic constraints CA flag", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
        private Boolean ca;

        @Schema(description = "Subject equals issuer", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
        private Boolean selfSigned;

        @Schema(description = "Signature verified with the issuer's key (the own key when self-signed); "
                + "null when the issuer is not in the input", example = "true")
        private Boolean signatureValid;

        @Schema(description = "Decoded certificate", requiredMode = Schema.RequiredMode.REQUIRED)
        private CertificateDetailsDTO details;
    }
}
