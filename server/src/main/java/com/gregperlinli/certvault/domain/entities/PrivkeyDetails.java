package com.gregperlinli.certvault.domain.entities;

import com.gregperlinli.certvault.domain.entities.CertificateDetails.PublicKeyInfo;
import lombok.*;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * Private Key Details
 *
 * @author gregPerlinLi
 * @version 2.0.0
 * @className {@code PrivkeyDetails}
 * @date 2025/4/21 11:27
 */
@Accessors(chain = true)
@AllArgsConstructor
@NoArgsConstructor
@ToString
@Getter
@Setter
@Data
public class PrivkeyDetails {

    /**
     * {@code RSA}, {@code EC}, {@code Ed25519}, {@code Ed448}, {@code X25519}, {@code X448} or the algorithm name
     */
    private String algorithm;

    /**
     * Algorithm OID
     */
    private String oid;

    /**
     * Key size in bits
     */
    private Integer size;

    /**
     * Named curve for EC keys, e.g. {@code P-256 (secp256r1)}
     */
    private String curve;

    /**
     * Curve OID for EC keys
     */
    private String curveOid;

    /**
     * Structure of the input: {@code PKCS#8}, {@code PKCS#1} or {@code SEC1}
     */
    private String format;

    /**
     * PEM label of the input, {@code null} for DER input
     */
    private String pemType;

    /**
     * Whether the input carries its public key (PKCS#8 v2 / SEC1 publicKey field)
     */
    private Boolean publicKeyEmbedded;

    /**
     * Result of the internal consistency check; {@code null} when there is nothing to check
     */
    private Boolean consistent;

    /**
     * Private key components in key order
     */
    private List<KeyParam> params;

    /**
     * Public key derived from the private key
     */
    private PublicKeyInfo publicKey;

    /**
     * Fingerprints of the derived public key
     */
    private KeyFingerprints fingerprints;

    /**
     * PKCS#8 DER encoding, Base64
     */
    private String encoded;

    /**
     * Private key component
     *
     * @param key   stable code, e.g. {@code privateExponent}, {@code prime1}, {@code privateValue}, {@code seed}
     * @param value uppercase hex
     */
    public record KeyParam(String key, String value) {
    }

    /**
     * Public key fingerprints
     *
     * @param sha256 SHA-256 of the DER SubjectPublicKeyInfo, uppercase hex
     * @param pin    SHA-256 of the DER SubjectPublicKeyInfo, Base64 (pin-sha256)
     * @param keyId  SHA-1 of the public key bits (RFC 5280 key identifier), uppercase hex
     */
    public record KeyFingerprints(String sha256, String pin, String keyId) {
    }

}
