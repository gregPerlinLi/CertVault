package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.entities.*;
import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.x509.*;
import org.bouncycastle.cert.X509CertificateHolder;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Extensions in issued certificates match what public certificates carry
 *
 * @author gregPerlinLi
 */
class CertExtensionsTest {

    private static final CertExtensions.Options OPTIONS = new CertExtensions.Options(
            "https://cv.example.com/pki/ca/{uuid}.crt", List.of("2.23.140.1.2.2"), "https://cv.example.com/cps");

    private static CaGenRequest caRequest(String algorithm, int keySize) {
        return new CaGenRequest().setAlgorithm(algorithm).setKeySize(keySize).setCountry("CN").setProvince("GD")
                .setCity("GZ").setOrganization("CV").setOrganizationalUnit("QA").setCommonName("Test CA")
                .setExpiry(3650).setComment("t").setExtensions(OPTIONS);
    }

    private static X509CertificateHolder cert(GenResponse r) throws Exception {
        return CertUtils.parseCertificate(r.getCert());
    }

    private static byte[] ski(X509CertificateHolder c) {
        return SubjectKeyIdentifier.getInstance(c.getExtension(Extension.subjectKeyIdentifier).getParsedValue())
                .getKeyIdentifier();
    }

    private static byte[] aki(X509CertificateHolder c) {
        return AuthorityKeyIdentifier.getInstance(c.getExtension(Extension.authorityKeyIdentifier).getParsedValue())
                .getKeyIdentifierOctets();
    }

    private static String caIssuers(X509CertificateHolder c) {
        Extension e = c.getExtension(Extension.authorityInfoAccess);
        if ( e == null ) {
            return null;
        }
        for (AccessDescription d : AuthorityInformationAccess.getInstance(e.getParsedValue()).getAccessDescriptions()) {
            if ( d.getAccessMethod().equals(AccessDescription.id_ad_caIssuers) ) {
                return d.getAccessLocation().getName().toString();
            }
        }
        return null;
    }

    private static List<String> policies(X509CertificateHolder c) {
        Extension e = c.getExtension(Extension.certificatePolicies);
        return e == null ? List.of() : Arrays.stream(CertificatePolicies.getInstance(e.getParsedValue()).getPolicyInformation())
                .map(p -> p.getPolicyIdentifier().getId()).toList();
    }

    @Test
    void chainCarriesPublicCertificateExtensions() throws Exception {
        GenResponse root = CaGenerator.generateCaCertificate(caRequest("EC", 384));
        X509CertificateHolder rootCert = cert(root);
        // Root: SKI, AKI = own SKI, no AIA, no policies
        assertArrayEquals(ski(rootCert), aki(rootCert));
        assertNull(caIssuers(rootCert));
        assertTrue(policies(rootCert).isEmpty());

        GenResponse intermediate = CaGenerator.generateCaCertificate(caRequest("EC", 384)
                .setCommonName("Test Issuing CA").setExpiry(1800).setParentCa(root.getCert()).setParentCaPrivkey(root.getPrivkey())
                .setAllowSubCa(false).setParentCaUuid(root.getUuid()));
        X509CertificateHolder intCert = cert(intermediate);
        assertArrayEquals(ski(rootCert), aki(intCert));
        assertEquals("https://cv.example.com/pki/ca/" + root.getUuid() + ".crt", caIssuers(intCert));
        assertEquals(List.of(CertExtensions.ANY_POLICY), policies(intCert));

        GenResponse leaf = SslCertGenerator.generateSslCertificate(new CertGenRequest()
                .setCa(intermediate.getCert()).setCaKey(intermediate.getPrivkey()).setKeySize(256)
                .setCountry("CN").setProvince("GD").setCity("GZ").setOrganization("CV").setOrganizationalUnit("QA")
                .setCommonName("a.example").setExpiry(90).setComment("t")
                .setSubjectAltNames(List.of(SubjectAltName.of(SubjectAltName.Type.DNS_NAME, "a.example")))
                .setExtensions(OPTIONS).setCaUuid(intermediate.getUuid()));
        X509CertificateHolder leafCert = cert(leaf);
        assertArrayEquals(ski(intCert), aki(leafCert));
        assertNotNull(leafCert.getExtension(Extension.subjectKeyIdentifier));
        assertEquals("https://cv.example.com/pki/ca/" + intermediate.getUuid() + ".crt", caIssuers(leafCert));
        assertEquals(List.of("2.23.140.1.2.2"), policies(leafCert));
        assertFalse(BasicConstraints.getInstance(leafCert.getExtension(Extension.basicConstraints).getParsedValue()).isCA());
        // EC keys only sign
        KeyUsage ku = KeyUsage.getInstance(leafCert.getExtension(Extension.keyUsage).getParsedValue());
        assertTrue(ku.hasUsages(KeyUsage.digitalSignature));
        assertFalse(ku.hasUsages(KeyUsage.keyEncipherment));
        // CPS qualifier is present
        PolicyInformation pi = CertificatePolicies.getInstance(
                leafCert.getExtension(Extension.certificatePolicies).getParsedValue()).getPolicyInformation()[0];
        assertEquals("https://cv.example.com/cps",
                PolicyQualifierInfo.getInstance(pi.getPolicyQualifiers().getObjectAt(0)).getQualifier().toString());

        // Renewal regenerates the managed extensions and keeps SAN / EKU, without duplicates
        GenResponse renewed = SslCertGenerator.renewSslCertificate(new CertRenewRequest()
                .setCa(intermediate.getCert()).setCaKey(intermediate.getPrivkey()).setUuid(leaf.getUuid())
                .setOldCert(leaf.getCert()).setOldPrivkey(leaf.getPrivkey()).setNewExpiry(30).setComment("t")
                .setExtensions(OPTIONS).setCaUuid(intermediate.getUuid()));
        X509CertificateHolder renewedCert = cert(renewed);
        List<ASN1ObjectIdentifier> oids = Arrays.asList(renewedCert.getExtensions().getExtensionOIDs());
        assertEquals(oids.size(), oids.stream().distinct().count(), "no duplicate extensions");
        assertNotNull(renewedCert.getExtension(Extension.subjectAlternativeName));
        assertNotNull(renewedCert.getExtension(Extension.extendedKeyUsage));
        assertEquals(caIssuers(leafCert), caIssuers(renewedCert));
        assertTrue(CertAnalyzer.verifySignature(renewedCert, intCert));
    }

    @Test
    void renewingAnOldCertificateAddsTheNewExtensions() throws Exception {
        GenResponse root = CaGenerator.generateCaCertificate(caRequest("RSA", 2048));
        // Issued without options, as before this change
        GenResponse old = SslCertGenerator.generateSslCertificate(new CertGenRequest()
                .setCa(root.getCert()).setCaKey(root.getPrivkey()).setKeySize(2048)
                .setCountry("CN").setProvince("GD").setCity("GZ").setOrganization("CV").setOrganizationalUnit("QA")
                .setCommonName("b.example").setExpiry(90).setComment("t"));
        assertTrue(policies(cert(old)).isEmpty());
        // RSA keeps key encipherment
        assertTrue(KeyUsage.getInstance(cert(old).getExtension(Extension.keyUsage).getParsedValue())
                .hasUsages(KeyUsage.keyEncipherment));

        GenResponse renewed = SslCertGenerator.renewSslCertificate(new CertRenewRequest()
                .setCa(root.getCert()).setCaKey(root.getPrivkey()).setUuid(old.getUuid())
                .setOldCert(old.getCert()).setOldPrivkey(old.getPrivkey()).setNewExpiry(30).setComment("t")
                .setExtensions(OPTIONS).setCaUuid(root.getUuid()));
        assertEquals(List.of("2.23.140.1.2.2"), policies(cert(renewed)));
        assertEquals("https://cv.example.com/pki/ca/" + root.getUuid() + ".crt", caIssuers(cert(renewed)));

        // CA renewal keeps the key identifier stable
        GenResponse renewedRoot = CaGenerator.renewCaCertificate(new CaRenewRequest()
                .setUuid(root.getUuid()).setOldCert(root.getCert()).setOldPrivkey(root.getPrivkey())
                .setNewExpiry(3000).setAllowSubCa(true).setComment("t").setExtensions(OPTIONS));
        assertArrayEquals(ski(cert(root)), ski(cert(renewedRoot)));
    }

    @Test
    void omitsAiaWithoutABaseUrl() throws Exception {
        GenResponse root = CaGenerator.generateCaCertificate(caRequest("RSA", 2048));
        GenResponse leaf = SslCertGenerator.generateSslCertificate(new CertGenRequest()
                .setCa(root.getCert()).setCaKey(root.getPrivkey()).setKeySize(2048)
                .setCountry("CN").setProvince("GD").setCity("GZ").setOrganization("CV").setOrganizationalUnit("QA")
                .setCommonName("c.example").setExpiry(90).setComment("t")
                .setExtensions(new CertExtensions.Options(null, List.of("2.23.140.1.2.1"), null))
                .setCaUuid(root.getUuid()));
        assertNull(caIssuers(cert(leaf)));
        assertEquals(List.of("2.23.140.1.2.1"), policies(cert(leaf)));
        assertNotNull(cert(leaf).getExtension(Extension.authorityKeyIdentifier));
    }
}
