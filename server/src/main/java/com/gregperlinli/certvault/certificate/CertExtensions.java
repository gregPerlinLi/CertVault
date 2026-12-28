package com.gregperlinli.certvault.certificate;

import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.DERIA5String;
import org.bouncycastle.asn1.DERSequence;
import org.bouncycastle.asn1.x509.*;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;

import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.List;

/**
 * Extensions that public certificates carry and CertVault adds to the ones it issues:
 * Subject / Authority Key Identifier, Authority Information Access (CA issuers), Certificate Policies and
 * CRL Distribution Points.
 *
 * @author gregPerlinLi
 * @since 2026-12-16
 */
public final class CertExtensions {

    /** The "any policy" OID, used for intermediate CAs */
    public static final String ANY_POLICY = "2.5.29.32.0";

    /**
     * What to write, resolved from the configuration
     *
     * @param caIssuersUrl URL template for the issuing CA certificate with {@code {uuid}}, null to skip AIA
     * @param policyOids   end-entity policy OIDs, empty to skip the extension on end-entity certificates
     * @param cpsUrl       CPS URL, null for none
     * @param crlUrl       URL template for the issuing CA's CRL with {@code {uuid}}, null to skip CRL DP
     */
    public record Options(String caIssuersUrl, List<String> policyOids, String cpsUrl, String crlUrl) {

        public static final Options NONE = new Options(null, List.of(), null, null);

        public Options(String caIssuersUrl, List<String> policyOids, String cpsUrl) {
            this(caIssuersUrl, policyOids, cpsUrl, null);
        }

        String caIssuers(String issuerUuid) {
            return caIssuersUrl == null || issuerUuid == null ? null : caIssuersUrl.replace("{uuid}", issuerUuid);
        }

        String crl(String issuerUuid) {
            return crlUrl == null || issuerUuid == null ? null : crlUrl.replace("{uuid}", issuerUuid);
        }
    }

    private CertExtensions() {
    }

    /**
     * Key identifiers; the authority key identifier is taken from the issuer's own SKI when it has one,
     * so chains link the same way the issuer advertises itself
     *
     * @param issuer issuer certificate, null for a self-signed root
     */
    public static void keyIdentifiers(X509v3CertificateBuilder builder, PublicKey subjectKey,
                                      X509CertificateHolder issuer, PublicKey issuerKey) throws Exception {
        JcaX509ExtensionUtils utils = utils();
        builder.addExtension(Extension.subjectKeyIdentifier, false, utils.createSubjectKeyIdentifier(subjectKey));
        AuthorityKeyIdentifier aki = null;
        if ( issuer != null ) {
            Extension ski = issuer.getExtension(Extension.subjectKeyIdentifier);
            if ( ski != null ) {
                aki = new AuthorityKeyIdentifier(SubjectKeyIdentifier.getInstance(ski.getParsedValue()).getKeyIdentifier());
            }
        }
        if ( aki == null ) {
            aki = utils.createAuthorityKeyIdentifier(issuer == null ? subjectKey : issuerKey);
        }
        builder.addExtension(Extension.authorityKeyIdentifier, false, aki);
    }

    /**
     * Authority Information Access with the issuing CA's certificate URL
     *
     * @param issuerUuid UUID of the issuing platform CA, null for self-signed roots
     */
    public static void authorityInfoAccess(X509v3CertificateBuilder builder, Options options, String issuerUuid)
            throws Exception {
        String url = options.caIssuers(issuerUuid);
        if ( url == null ) {
            return;
        }
        builder.addExtension(Extension.authorityInfoAccess, false, new AuthorityInformationAccess(
                new AccessDescription(AccessDescription.id_ad_caIssuers,
                        new GeneralName(GeneralName.uniformResourceIdentifier, url))));
    }

    /**
     * CRL Distribution Points pointing at the issuing CA's CRL. Non-critical (RFC 5280 §4.2.1.13).
     *
     * @param issuerUuid UUID of the issuing platform CA, null for self-signed roots
     */
    public static void crlDistributionPoints(X509v3CertificateBuilder builder, Options options, String issuerUuid)
            throws Exception {
        String url = options.crl(issuerUuid);
        if ( url == null ) {
            return;
        }
        GeneralNames names = new GeneralNames(new GeneralName(GeneralName.uniformResourceIdentifier, url));
        builder.addExtension(Extension.cRLDistributionPoints, false, new CRLDistPoint(new DistributionPoint[]{
                new DistributionPoint(new DistributionPointName(names), null, null)}));
    }

    /**
     * Certificate Policies: end entities get the configured policies, intermediate CAs {@code anyPolicy}
     * so they do not narrow what their subordinates may assert. Roots carry no policies.
     */
    public static void certificatePolicies(X509v3CertificateBuilder builder, Options options, boolean intermediateCa)
            throws Exception {
        List<String> oids = intermediateCa ? List.of(ANY_POLICY) : options.policyOids();
        if ( oids.isEmpty() ) {
            return;
        }
        List<PolicyInformation> policies = new ArrayList<>();
        for (String oid : oids) {
            ASN1ObjectIdentifier id = new ASN1ObjectIdentifier(oid);
            if ( options.cpsUrl() != null ) {
                policies.add(new PolicyInformation(id, new DERSequence(new PolicyQualifierInfo(options.cpsUrl()))));
            } else {
                policies.add(new PolicyInformation(id));
            }
        }
        builder.addExtension(Extension.certificatePolicies, false,
                new CertificatePolicies(policies.toArray(new PolicyInformation[0])));
    }

    /**
     * Whether the extension is regenerated by this class (and must not be copied over on renewal)
     */
    public static boolean managed(ASN1ObjectIdentifier oid) {
        return oid.equals(Extension.subjectKeyIdentifier) || oid.equals(Extension.authorityKeyIdentifier)
                || oid.equals(Extension.authorityInfoAccess) || oid.equals(Extension.certificatePolicies)
                || oid.equals(Extension.basicConstraints) || oid.equals(Extension.cRLDistributionPoints);
    }

    private static JcaX509ExtensionUtils utils() throws NoSuchAlgorithmException {
        return new JcaX509ExtensionUtils();
    }

    /** Validates a policy OID or a URL early, with a clear message */
    public static void validate(Options options) {
        for (String oid : options.policyOids()) {
            try {
                new ASN1ObjectIdentifier(oid);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("Invalid certificate policy OID in pki.policy-oids: " + oid);
            }
        }
        if ( options.cpsUrl() != null ) {
            new DERIA5String(options.cpsUrl(), true);
        }
    }
}
