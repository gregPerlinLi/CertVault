package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.dto.CertChainDTO;
import org.bouncycastle.cert.X509CertificateHolder;

/**
 * Finds CAs managed by this platform while analysing a certificate chain
 *
 * @author gregPerlinLi
 */
public interface PlatformCaLookup {

    /**
     * A platform CA certificate together with what the current user may see of it
     *
     * @param cert the CA certificate
     * @param info shown to the user
     */
    record Match(X509CertificateHolder cert, CertChainDTO.PlatformCa info) {
    }

    /**
     * A platform CA whose key verifies the certificate's signature
     *
     * @param cert certificate to find the issuer of
     * @return the issuer, or {@code null}
     */
    Match findIssuer(X509CertificateHolder cert);

    /**
     * Every platform certificate whose key verifies the signature: a cross-signed CA has several
     *
     * @param cert certificate to find the issuers of
     * @return issuers, may be empty
     */
    default java.util.List<Match> findIssuers(X509CertificateHolder cert) {
        Match m = findIssuer(cert);
        return m == null ? java.util.List.of() : java.util.List.of(m);
    }

    /**
     * Other platform certificates with the same name and key: cross certificates of the CA, or its usual one
     */
    default java.util.List<Match> siblings(X509CertificateHolder cert) {
        return java.util.List.of();
    }

    /**
     * The platform CA that is exactly this certificate
     *
     * @param cert certificate supplied by the user
     * @return the CA, or {@code null}
     */
    Match identify(X509CertificateHolder cert);

    /**
     * No platform CAs
     */
    PlatformCaLookup NONE = new PlatformCaLookup() {
        @Override
        public Match findIssuer(X509CertificateHolder cert) {
            return null;
        }

        @Override
        public Match identify(X509CertificateHolder cert) {
            return null;
        }
    };
}
