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
            + "INCOMPLETE: the issuer of the last certificate is missing (also from the system trust store); "
            + "BROKEN: a signature does not verify against its issuer",
            example = "COMPLETE", requiredMode = Schema.RequiredMode.REQUIRED)
    private String status;

    @Schema(description = "The root is trusted by this server's system trust store (supplied or completed from it)",
            example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean rootTrusted;

    @Schema(description = "The root is a CA managed by this platform (supplied or completed from it)",
            example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean rootPlatform;

    @Schema(description = "Number of duplicate certificates that were ignored", example = "0",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer duplicates;

    @Schema(description = "Chain from the leaf (first) to the root (last)", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<ChainCert> chain;

    @Schema(description = "Certificates in the input that are not part of the chain",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private List<ChainCert> unrelated;

    @Schema(description = "Further complete chains of the same certificate, each ending at another root, when a CA is "
            + "cross-signed. Their own alternatives and unrelated certificates are empty.")
    private List<CertChainDTO> alternatives = List.of();

    public CertChainDTO(String status, Boolean rootTrusted, Boolean rootPlatform, Integer duplicates,
                        List<ChainCert> chain, List<ChainCert> unrelated) {
        this(status, rootTrusted, rootPlatform, duplicates, chain, unrelated, List.of());
    }

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class ChainCert {

        @Schema(description = "Position in the input (0-based); null when taken from the trust store", example = "0")
        private Integer inputIndex;

        @Schema(description = "INPUT: supplied by the user; TRUST_STORE: completed from the system trust store; "
                + "TRUST_STORE_MATCH: supplied and also present in the system trust store; "
                + "PLATFORM: completed from this platform's CAs; PLATFORM_MATCH: supplied and also a platform CA",
                example = "INPUT", requiredMode = Schema.RequiredMode.REQUIRED)
        private String source;

        @Schema(description = "Basic constraints CA flag", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
        private Boolean ca;

        @Schema(description = "Subject equals issuer", example = "false", requiredMode = Schema.RequiredMode.REQUIRED)
        private Boolean selfSigned;

        @Schema(description = "Signature verified with the issuer's key (the own key when self-signed); "
                + "null when the issuer is not in the input", example = "true")
        private Boolean signatureValid;

        @Schema(description = "Decoded certificate", requiredMode = Schema.RequiredMode.REQUIRED)
        private CertificateDetailsDTO details;

        @Schema(description = "Set when the certificate is a CA managed by this platform")
        private PlatformCa platformCa;

        public ChainCert(Integer inputIndex, String source, Boolean ca, Boolean selfSigned,
                         Boolean signatureValid, CertificateDetailsDTO details) {
            this(inputIndex, source, ca, selfSigned, signatureValid, details, null);
        }
    }

    /**
     * A CA managed by this platform. The UUID and comment are only disclosed to users who may access the CA.
     */
    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class PlatformCa {

        @Schema(description = "The current user owns or is bound to the CA (or is a superadmin)", example = "true",
                requiredMode = Schema.RequiredMode.REQUIRED)
        private Boolean accessible;

        @Schema(description = "CA UUID, only when accessible", example = "a33a8d93-e0a9-4068-90bb-da22395c1f40")
        private String uuid;

        @Schema(description = "CA comment, only when accessible", example = "GDUTNIC Root CA")
        private String comment;

        @Schema(description = "Whether the CA is enabled, only when accessible", example = "true")
        private Boolean available;
    }
}
