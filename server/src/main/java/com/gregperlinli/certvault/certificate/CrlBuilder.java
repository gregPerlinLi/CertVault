package com.gregperlinli.certvault.certificate;

import org.bouncycastle.asn1.x509.AuthorityKeyIdentifier;
import org.bouncycastle.asn1.x509.CRLNumber;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.SubjectKeyIdentifier;
import org.bouncycastle.cert.X509CRLHolder;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.X509v2CRLBuilder;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.math.BigInteger;
import java.security.PrivateKey;
import java.util.Date;
import java.util.List;

/**
 * Builds and signs an X.509 v2 CRL (RFC 5280 §5) for one CA
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
public final class CrlBuilder {

    /**
     * One revoked certificate
     *
     * @param serial         serial number
     * @param revokedAt      revocation time
     * @param reason         RFC 5280 CRLReason code; 0 (unspecified) is written without the extension
     * @param invalidityDate when the key is known or suspected to have been compromised, or {@code null}
     */
    public record Entry(BigInteger serial, Date revokedAt, int reason, Date invalidityDate) {
    }

    private CrlBuilder() {
    }

    /**
     * @param ca         issuing CA certificate
     * @param caKey      its private key
     * @param number     CRL number, strictly increasing per CA
     * @param thisUpdate issue time
     * @param nextUpdate when the next CRL will be issued at the latest
     * @param entries    revoked certificates
     * @return DER encoded CRL
     */
    public static byte[] build(X509CertificateHolder ca, PrivateKey caKey, long number, Date thisUpdate,
                               Date nextUpdate, List<Entry> entries) throws Exception {
        // The issuer must be byte-identical to the CA subject
        X509v2CRLBuilder builder = new X509v2CRLBuilder(ca.getSubject(), thisUpdate);
        builder.setNextUpdate(nextUpdate);
        builder.addExtension(Extension.authorityKeyIdentifier, false, authorityKeyIdentifier(ca));
        builder.addExtension(Extension.cRLNumber, false, new CRLNumber(BigInteger.valueOf(number)));
        for (Entry e : entries) {
            if ( e.invalidityDate() != null ) {
                builder.addCRLEntry(e.serial(), e.revokedAt(), e.reason(), e.invalidityDate());
            } else {
                // Bouncy Castle omits the reasonCode extension for 0 (unspecified), as RFC 5280 §5.3.1 asks
                builder.addCRLEntry(e.serial(), e.revokedAt(), e.reason());
            }
        }
        X509CRLHolder crl = builder.build(signer(ca, caKey));
        return crl.getEncoded();
    }

    /**
     * The AKI matches the CA's own SKI when it has one, like the AKI of the certificates it issues
     */
    private static AuthorityKeyIdentifier authorityKeyIdentifier(X509CertificateHolder ca) throws Exception {
        Extension ski = ca.getExtension(Extension.subjectKeyIdentifier);
        if ( ski != null ) {
            return new AuthorityKeyIdentifier(SubjectKeyIdentifier.getInstance(ski.getParsedValue()).getKeyIdentifier());
        }
        return new JcaX509ExtensionUtils().createAuthorityKeyIdentifier(ca.getSubjectPublicKeyInfo());
    }

    /** Same algorithms as certificates are signed with (see CaGenerator) */
    private static ContentSigner signer(X509CertificateHolder ca, PrivateKey key) throws Exception {
        String algorithm = switch (key.getAlgorithm()) {
            case "RSA" -> "SHA256WithRSAEncryption";
            case "EC", "ECDSA" -> "SHA256withECDSA";
            case "Ed25519", "EdDSA" -> "Ed25519";
            default -> throw new IllegalArgumentException("Unsupported CA key algorithm: " + key.getAlgorithm());
        };
        return new JcaContentSignerBuilder(algorithm).setProvider("BC").build(key);
    }

    /** Lowercase hex without leading zeros, the key used to look serials up */
    public static String hex(BigInteger serial) {
        return serial.toString(16);
    }
}
