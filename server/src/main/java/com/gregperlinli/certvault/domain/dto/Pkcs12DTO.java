package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Contents of a PKCS#12 (PFX) file
 *
 * @author gregPerlinLi
 */
@Schema(name = "PKCS12 DTO", description = "Certificates and private keys in a PFX file. When the file is locked only "
        + "passwordRequired / wrongPassword and the MAC information are set.")
@AllArgsConstructor
@NoArgsConstructor
@Data
public class Pkcs12DTO {

    @Schema(description = "The file is password protected and no password was given", example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean passwordRequired;

    @Schema(description = "The given password does not open the file", example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean wrongPassword;

    @Schema(description = "Integrity MAC digest, null when the file has no MAC", example = "SHA-256")
    private String macAlgorithm;

    @Schema(description = "MAC key derivation iterations", example = "2048")
    private Integer macIterations;

    @Schema(description = "Algorithms protecting the certificates and keys", example = "[\"PBES2 (AES-256-CBC, PBKDF2-SHA-256)\"]")
    private List<String> encryption;

    @Schema(description = "Outdated protection (RC2, RC4, 3DES or SHA-1)", example = "false",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean legacy;

    @Schema(description = "Certificates analysed as a chain, null when the file holds none")
    private CertChainDTO chain;

    @Schema(description = "Friendly names of the certificates by input index")
    private List<String> certificateNames;

    @Schema(description = "Private keys")
    private List<Key> keys;

    @AllArgsConstructor
    @NoArgsConstructor
    @Data
    public static class Key {

        @Schema(description = "Friendly name", example = "server")
        private String friendlyName;

        @Schema(description = "Input index of the certificate whose public key matches, null when none does",
                example = "0")
        private Integer certificateIndex;

        @Schema(description = "Decoded private key", requiredMode = Schema.RequiredMode.REQUIRED)
        private PrivkeyDetailsDTO details;
    }
}
