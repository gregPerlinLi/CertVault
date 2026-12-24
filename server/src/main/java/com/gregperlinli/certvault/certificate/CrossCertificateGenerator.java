package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.x509.AuthorityKeyIdentifier;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.asn1.x509.SubjectKeyIdentifier;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.math.BigInteger;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.util.Date;

/**
 * Signs another certificate for an existing CA: same name, key and key identifier, different issuer. Certificates
 * the CA issued then also chain to that issuer's root.
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
public final class CrossCertificateGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();

    private CrossCertificateGenerator() {
    }

    /**
     * @param subject    current certificate of the CA to vouch for
     * @param issuer     certificate of the signing CA
     * @param issuerKey  its private key
     * @param issuerUuid its UUID, for the AIA and CRL URLs
     * @param pathLen    levels of CAs allowed below the subject
     */
    public static X509CertificateHolder generate(X509CertificateHolder subject, X509CertificateHolder issuer,
                                                 PrivateKey issuerKey, String issuerUuid, int pathLen, Date notBefore,
                                                 Date notAfter, CertExtensions.Options options) throws Exception {
        // Names are copied as they are: some clients compare the encoded bytes
        X509v3CertificateBuilder builder = new X509v3CertificateBuilder(issuer.getSubject(),
                new BigInteger(127, RANDOM).setBit(126), notBefore, notAfter, subject.getSubject(),
                subject.getSubjectPublicKeyInfo());
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(pathLen));
        builder.addExtension(Extension.keyUsage, true,
                new KeyUsage(KeyUsage.digitalSignature | KeyUsage.keyCertSign | KeyUsage.cRLSign));
        builder.addExtension(Extension.subjectKeyIdentifier, false, keyIdentifier(subject));
        builder.addExtension(Extension.authorityKeyIdentifier, false,
                new AuthorityKeyIdentifier(keyIdentifier(issuer).getKeyIdentifier()));
        CertExtensions.authorityInfoAccess(builder, options, issuerUuid);
        CertExtensions.crlDistributionPoints(builder, options, issuerUuid);
        CertExtensions.certificatePolicies(builder, options, true);
        // What the CA is limited to must hold on every path
        for (ASN1ObjectIdentifier oid : new ASN1ObjectIdentifier[]{Extension.nameConstraints, Extension.extendedKeyUsage}) {
            if ( subject.getExtension(oid) != null ) {
                builder.addExtension(subject.getExtension(oid));
            }
        }
        return builder.build(new JcaContentSignerBuilder(signatureAlgorithm(issuer))
                .setProvider(new BouncyCastleProvider()).build(issuerKey));
    }

    /** The subject key identifier certificates already issued refer to; computed only when there is none */
    private static SubjectKeyIdentifier keyIdentifier(X509CertificateHolder cert) throws Exception {
        Extension ski = cert.getExtension(Extension.subjectKeyIdentifier);
        return ski != null ? SubjectKeyIdentifier.getInstance(ski.getParsedValue())
                : new JcaX509ExtensionUtils().createSubjectKeyIdentifier(cert.getSubjectPublicKeyInfo());
    }

    /** Depends on the key that signs, not on the key being signed */
    static String signatureAlgorithm(X509CertificateHolder signer) throws Exception {
        String key = new JcaX509CertificateConverter().setProvider(new BouncyCastleProvider()).getCertificate(signer)
                .getPublicKey().getAlgorithm();
        return switch ( key ) {
            case "RSA" -> "SHA256WithRSAEncryption";
            case "EC", "ECDSA" -> "SHA256withECDSA";
            case "Ed25519", "EdDSA" -> "Ed25519";
            default -> throw new IllegalArgumentException("Unsupported key algorithm: " + key);
        };
    }

    /** Certificate as stored in the database: Base64 of PEM */
    public static String encode(X509CertificateHolder cert) throws Exception {
        return CertUtils.encodePem("CERTIFICATE", cert.getEncoded());
    }
}
