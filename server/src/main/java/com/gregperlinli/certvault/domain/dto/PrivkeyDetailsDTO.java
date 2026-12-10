package com.gregperlinli.certvault.domain.dto;

import com.gregperlinli.certvault.domain.entities.CertificateDetails.PublicKeyInfo;
import com.gregperlinli.certvault.domain.entities.PrivkeyDetails;
import com.gregperlinli.certvault.domain.entities.PrivkeyDetails.KeyFingerprints;
import com.gregperlinli.certvault.domain.entities.PrivkeyDetails.KeyParam;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.util.List;

/**
 * Private Key Details DTO
 *
 * @author gregPerlinLi
 * @version 2.0.0
 * @className {@code PrivkeyDetailsDTO}
 * @date 2025/4/21 14:20
 */
@Schema(
        name = "Private Key Details DTO",
        description = "Decoded private key. Parameter keys are stable codes for the client to localize; binary values are uppercase hex.",
        example = """
        {
            "algorithm": "EC",
            "oid": "1.2.840.10045.2.1",
            "size": 256,
            "curve": "P-256 (secp256r1)",
            "curveOid": "1.2.840.10045.3.1.7",
            "format": "SEC1",
            "pemType": "EC PRIVATE KEY",
            "publicKeyEmbedded": true,
            "consistent": true,
            "params": [{"key": "privateValue", "value": "3C0F..."}],
            "publicKey": {
                "algorithm": "EC",
                "oid": "1.2.840.10045.2.1",
                "size": 256,
                "curve": "P-256 (secp256r1)",
                "exponent": null,
                "value": "04A1B2...",
                "encoded": "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE..."
            },
            "fingerprints": {"sha256": "9F86D0...", "pin": "n4bQgYhMfWWaL+qgxVrQFaO/TxsrC4Is0V1sFbDwCgg=", "keyId": "A94A8F..."},
            "encoded": "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQg..."
        }
        """
)
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Data
public class PrivkeyDetailsDTO {

    @Schema(description = "Key algorithm: RSA, EC, Ed25519, Ed448, X25519, X448 or the algorithm name", example = "RSA", requiredMode = Schema.RequiredMode.REQUIRED)
    private String algorithm;

    @Schema(description = "Algorithm OID", example = "1.2.840.113549.1.1.1", requiredMode = Schema.RequiredMode.REQUIRED)
    private String oid;

    @Schema(description = "Key size in bits", example = "2048")
    private Integer size;

    @Schema(description = "Named curve (EC only)", example = "P-256 (secp256r1)")
    private String curve;

    @Schema(description = "Curve OID (EC only)", example = "1.2.840.10045.3.1.7")
    private String curveOid;

    @Schema(description = "Structure of the input key: PKCS#8, PKCS#1 or SEC1", example = "PKCS#1", requiredMode = Schema.RequiredMode.REQUIRED)
    private String format;

    @Schema(description = "PEM label of the input, null for DER input", example = "RSA PRIVATE KEY")
    private String pemType;

    @Schema(description = "Whether the input carries its public key", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean publicKeyEmbedded;

    @Schema(description = "Internal consistency check result, null when there is nothing to check")
    private Boolean consistent;

    @Schema(description = "Private key components in key order", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<KeyParam> params;

    @Schema(description = "Public key derived from the private key")
    private PublicKeyInfo publicKey;

    @Schema(description = "Fingerprints of the derived public key")
    private KeyFingerprints fingerprints;

    @Schema(description = "PKCS#8 DER encoding, Base64", requiredMode = Schema.RequiredMode.REQUIRED)
    private String encoded;

    public PrivkeyDetailsDTO(PrivkeyDetails d) {
        this.algorithm = d.getAlgorithm();
        this.oid = d.getOid();
        this.size = d.getSize();
        this.curve = d.getCurve();
        this.curveOid = d.getCurveOid();
        this.format = d.getFormat();
        this.pemType = d.getPemType();
        this.publicKeyEmbedded = d.getPublicKeyEmbedded();
        this.consistent = d.getConsistent();
        this.params = d.getParams();
        this.publicKey = d.getPublicKey();
        this.fingerprints = d.getFingerprints();
        this.encoded = d.getEncoded();
    }

}
