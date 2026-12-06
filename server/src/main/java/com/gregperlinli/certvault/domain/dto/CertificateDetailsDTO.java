package com.gregperlinli.certvault.domain.dto;

import com.gregperlinli.certvault.domain.entities.CertificateDetails;
import com.gregperlinli.certvault.domain.entities.CertificateDetails.*;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Certificate Details DTO
 *
 * @author gregPerlinLi
 * @version 2.0.0
 * @className {@code CertificateDetailsDTO}
 * @date 2025/3/17 15:34
 */
@Schema(
        name = "Certificate Details DTO",
        description = "Decoded X.509 certificate. Enumerated values (extension keys, key usages, EKU) are stable codes for the client to localize; OIDs are always included for unknown items.",
        example = """
        {
            "version": 3,
            "serialNumber": "0F2A9C1E7B",
            "subject": [
                {"oid": "2.5.4.6", "key": "C", "value": "CN"},
                {"oid": "2.5.4.10", "key": "O", "value": "GregPerlinLi"},
                {"oid": "2.5.4.3", "key": "CN", "value": "a.b.c"}
            ],
            "issuer": [
                {"oid": "2.5.4.3", "key": "CN", "value": "CertVault Root"}
            ],
            "notBefore": "2025-03-16T17:47:31+08:00",
            "notAfter": "2025-04-15T17:47:31+08:00",
            "signatureAlgorithm": {"oid": "1.2.840.10045.4.3.2", "name": "ECDSA with SHA-256"},
            "signature": "3045022100...",
            "publicKey": {
                "algorithm": "EC",
                "oid": "1.2.840.10045.2.1",
                "size": 256,
                "curve": "P-256 (secp256r1)",
                "exponent": null,
                "value": "04A1B2...",
                "encoded": "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE..."
            },
            "fingerprints": {"sha256": "9F86D0...", "sha1": "A94A8F..."},
            "extensions": [
                {
                    "oid": "2.5.29.17",
                    "key": "subjectAltName",
                    "critical": false,
                    "values": [
                        {"kind": "dns", "value": "a.b.c", "oid": null},
                        {"kind": "ip", "value": "10.18.0.1", "oid": null}
                    ]
                },
                {
                    "oid": "2.5.29.37",
                    "key": "extKeyUsage",
                    "critical": false,
                    "values": [{"kind": "eku", "value": "serverAuth", "oid": "1.3.6.1.5.5.7.3.1"}]
                }
            ]
        }
        """
)
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Data
public class CertificateDetailsDTO {

    @Schema(description = "X.509 version", example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer version;

    @Schema(description = "Serial number, uppercase hex", example = "0F2A9C1E7B", requiredMode = Schema.RequiredMode.REQUIRED)
    private String serialNumber;

    @Schema(description = "Subject attributes in certificate order", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<NameAttribute> subject;

    @Schema(description = "Issuer attributes in certificate order", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<NameAttribute> issuer;

    @Schema(description = "Not Before of the certificate", example = "2025-03-16T17:47:31+08:00", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDateTime notBefore;

    @Schema(description = "Not After of the certificate", example = "2025-04-15T17:47:31+08:00", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDateTime notAfter;

    @Schema(description = "Signature algorithm", requiredMode = Schema.RequiredMode.REQUIRED)
    private Algorithm signatureAlgorithm;

    @Schema(description = "Signature value, uppercase hex", requiredMode = Schema.RequiredMode.REQUIRED)
    private String signature;

    @Schema(description = "Subject public key", requiredMode = Schema.RequiredMode.REQUIRED)
    private PublicKeyInfo publicKey;

    @Schema(description = "SHA-256 and SHA-1 fingerprints of the DER certificate", requiredMode = Schema.RequiredMode.REQUIRED)
    private Fingerprints fingerprints;

    @Schema(description = "Extensions in certificate order", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<ExtensionInfo> extensions;

    public CertificateDetailsDTO(CertificateDetails certificateDetails) {
        this.version = certificateDetails.getVersion();
        this.serialNumber = certificateDetails.getSerialNumber();
        this.subject = certificateDetails.getSubject();
        this.issuer = certificateDetails.getIssuer();
        this.notBefore = certificateDetails.getNotBefore();
        this.notAfter = certificateDetails.getNotAfter();
        this.signatureAlgorithm = certificateDetails.getSignatureAlgorithm();
        this.signature = certificateDetails.getSignature();
        this.publicKey = certificateDetails.getPublicKey();
        this.fingerprints = certificateDetails.getFingerprints();
        this.extensions = certificateDetails.getExtensions();
    }

}
