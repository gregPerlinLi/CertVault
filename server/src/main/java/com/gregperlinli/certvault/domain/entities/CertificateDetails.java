package com.gregperlinli.certvault.domain.entities;

import lombok.*;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Certificate Details
 *
 * @author gregPerlinLi
 * @version 2.0.0
 * @className {@code CertificateDetails}
 * @date 2025/3/15 16:02
 */
@Accessors(chain = true)
@AllArgsConstructor
@NoArgsConstructor
@ToString
@Getter
@Setter
@Data
public class CertificateDetails {

    /**
     * X.509 version (1, 2 or 3)
     */
    private Integer version;

    /**
     * Serial number, uppercase hex
     */
    private String serialNumber;

    /**
     * Subject attributes, most specific first
     */
    private List<NameAttribute> subject;

    /**
     * Issuer attributes, most specific first
     */
    private List<NameAttribute> issuer;

    /**
     * Not before
     */
    private LocalDateTime notBefore;

    /**
     * Not after
     */
    private LocalDateTime notAfter;

    /**
     * Signature algorithm
     */
    private Algorithm signatureAlgorithm;

    /**
     * Signature value, uppercase hex
     */
    private String signature;

    /**
     * Subject public key
     */
    private PublicKeyInfo publicKey;

    /**
     * Fingerprints of the DER encoded certificate
     */
    private Fingerprints fingerprints;

    /**
     * Extensions in certificate order
     */
    private List<ExtensionInfo> extensions;

    /**
     * Distinguished name attribute
     *
     * @param oid   attribute type OID
     * @param key   short name such as {@code CN}, or {@code null} when unknown
     * @param value attribute value
     */
    public record NameAttribute(String oid, String key, String value) {
    }

    /**
     * Algorithm identifier
     *
     * @param oid  algorithm OID
     * @param name human readable name, e.g. {@code ECDSA with SHA-256}
     */
    public record Algorithm(String oid, String name) {
    }

    /**
     * Subject public key information
     *
     * @param algorithm {@code RSA}, {@code EC}, {@code Ed25519}, {@code Ed448} or the algorithm OID
     * @param oid       algorithm OID
     * @param size      key size in bits
     * @param curve     named curve, e.g. {@code P-256 (secp256r1)}
     * @param exponent  RSA public exponent
     * @param value     RSA modulus or raw public key bytes, uppercase hex
     * @param encoded   DER SubjectPublicKeyInfo, Base64
     */
    public record PublicKeyInfo(String algorithm, String oid, Integer size, String curve,
                                String exponent, String value, String encoded) {
    }

    /**
     * Certificate fingerprints, uppercase hex
     *
     * @param sha256 SHA-256 digest
     * @param sha1   SHA-1 digest
     */
    public record Fingerprints(String sha256, String sha1) {
    }

    /**
     * Certificate extension
     *
     * @param oid      extension OID
     * @param key      stable extension code such as {@code subjectAltName}, or {@code null} when unknown
     * @param critical critical flag
     * @param values   decoded values
     */
    public record ExtensionInfo(String oid, String key, boolean critical, List<ExtensionValue> values) {
    }

    /**
     * Decoded extension value
     *
     * @param kind  value kind, e.g. {@code dns}, {@code ip}, {@code keyUsage}, {@code eku}, {@code hex}
     * @param value value; a stable code for enumerated kinds, otherwise display text
     * @param oid   related OID when the value is an object identifier
     */
    public record ExtensionValue(String kind, String value, String oid) {
    }

}
