package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.entities.CaGenRequest;
import com.gregperlinli.certvault.domain.entities.CaRenewRequest;
import com.gregperlinli.certvault.domain.entities.GenResponse;
import com.gregperlinli.certvault.domain.exception.CertGenException;
import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.asn1.DERPrintableString;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.*;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CA certificates that relying parties can really build a path through: path lengths, renewal of imported CAs, names
 *
 * @author gregPerlinLi
 */
public class CaPathTest {

    /** A CA certificate made elsewhere, with PrintableString names and a name constraint */
    public record External(KeyPair key, X509CertificateHolder cert) {
        public String certBase64() throws Exception {
            return pem("CERTIFICATE", cert.getEncoded());
        }

        public String keyBase64() {
            return pem("PRIVATE KEY", key.getPrivate().getEncoded());
        }
    }

    private static String pem(String type, byte[] der) {
        return Base64.getEncoder().encodeToString(("-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(der) + "\n-----END " + type + "-----\n").getBytes());
    }

    public static External external(String cn, External issuer, Integer pathLen) throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(384);
        KeyPair key = g.generateKeyPair();
        X500Name name = new X500NameBuilder().addRDN(BCStyle.O, new DERPrintableString("Elsewhere"))
                .addRDN(BCStyle.CN, new DERPrintableString(cn)).build();
        long now = System.currentTimeMillis();
        var b = new JcaX509v3CertificateBuilder(issuer == null ? name : issuer.cert.getSubject(), BigInteger.valueOf(now),
                new Date(now - 60_000), new Date(now + 3000L * 86_400_000), name, key.getPublic());
        b.addExtension(Extension.basicConstraints, true,
                pathLen == null ? new BasicConstraints(true) : new BasicConstraints(pathLen));
        b.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
        b.addExtension(Extension.nameConstraints, true, new NameConstraints(new GeneralSubtree[]{
                new GeneralSubtree(new GeneralName(GeneralName.dNSName, "example.com"))}, null));
        return new External(key, b.build(new JcaContentSignerBuilder("SHA384withECDSA")
                .build((issuer == null ? key : issuer.key).getPrivate())));
    }

    private static GenResponse issue(String parentCert, String parentKey, boolean allowSubCa) {
        return CaGenerator.generateCaCertificate(new CaGenRequest().setAlgorithm("EC").setKeySize(384)
                .setParentCa(parentCert).setParentCaPrivkey(parentKey).setAllowSubCa(allowSubCa)
                .setCountry("CN").setProvince("GD").setCity("GZ").setOrganization("CV").setOrganizationalUnit("QA")
                .setCommonName("CA " + UUID.randomUUID()).setExpiry(parentCert == null ? 3650 : allowSubCa ? 2000 : 1000).setComment("t"));
    }

    /** Validate root -> … -> last with the JDK's PKIX implementation */
    private static void validate(String... chain) throws Exception {
        List<X509Certificate> certs = new ArrayList<>();
        for ( String c : chain ) {
            certs.add(new JcaX509CertificateConverter().getCertificate(CertUtils.parseCertificate(c)));
        }
        PKIXParameters params = new PKIXParameters(Set.of(new TrustAnchor(certs.removeFirst(), null)));
        params.setRevocationEnabled(false);
        CertPathValidator.getInstance("PKIX").validate(
                CertificateFactory.getInstance("X.509").generateCertPath(certs.reversed()), params);
    }

    @Test
    void everyLevelUsesUpPathLength() throws Exception {
        GenResponse root = issue(null, null, true);
        GenResponse first = issue(root.getCert(), root.getPrivkey(), true);
        CertGenException e = assertThrows(CertGenException.class, () -> issue(first.getCert(), first.getPrivkey(), true));
        assertTrue(e.getMessage().contains("cannot issue further CAs"), e.getMessage());
        GenResponse second = issue(first.getCert(), first.getPrivkey(), false);
        assertThrows(CertGenException.class, () -> issue(second.getCert(), second.getPrivkey(), false));
        validate(root.getCert(), first.getCert(), second.getCert());
        assertEquals(1, CertUtils.getPathLen(CertUtils.parseCertificate(first.getCert())));
        assertEquals(0, CertUtils.getPathLen(CertUtils.parseCertificate(second.getCert())));

        External limited = external("Limited", null, 0);
        assertThrows(CertGenException.class, () -> issue(limited.certBase64(), limited.keyBase64(), false));
    }

    @Test
    void importedIntermediatesAreNotRenewedWithTheirOwnKey() throws Exception {
        External intermediate = external("Intermediate", external("Root", null, null), 0);
        CertGenException e = assertThrows(CertGenException.class, () -> CaGenerator.renewCaCertificate(new CaRenewRequest()
                .setOldCert(intermediate.certBase64()).setOldPrivkey(intermediate.keyBase64()).setNewExpiry(100)));
        assertTrue(e.getMessage().contains("outside this platform"), e.getMessage());
    }

    @Test
    void renewedRootsKeepTheirConstraintsAndName() throws Exception {
        External root = external("Root", null, 1);
        X509CertificateHolder renewed = CertUtils.parseCertificate(CaGenerator.renewCaCertificate(new CaRenewRequest()
                .setOldCert(root.certBase64()).setOldPrivkey(root.keyBase64()).setNewExpiry(100)).getCert());
        assertTrue(CertUtils.isSelfSigned(renewed));
        assertEquals(1, CertUtils.getPathLen(renewed));
        assertEquals(root.cert.getExtension(Extension.nameConstraints), renewed.getExtension(Extension.nameConstraints));
        assertArrayEquals(root.cert.getSubject().getEncoded(), renewed.getSubject().getEncoded());
        assertArrayEquals(root.cert.getSubject().getEncoded(), renewed.getIssuer().getEncoded());
    }

    @Test
    void issuerNameIsCopiedByteForByte() throws Exception {
        External root = external("Root", null, null);
        GenResponse sub = issue(root.certBase64(), root.keyBase64(), false);
        X509CertificateHolder cert = CertUtils.parseCertificate(sub.getCert());
        assertArrayEquals(root.cert.getSubject().getEncoded(), cert.getIssuer().getEncoded());
        validate(root.certBase64(), sub.getCert());

        X509CertificateHolder renewed = CertUtils.parseCertificate(CaGenerator.renewCaCertificate(new CaRenewRequest()
                .setParentCa(root.certBase64()).setParentCaPrivkey(root.keyBase64())
                .setOldCert(sub.getCert()).setOldPrivkey(sub.getPrivkey()).setNewExpiry(100)).getCert());
        assertArrayEquals(root.cert.getSubject().getEncoded(), renewed.getIssuer().getEncoded());
        assertArrayEquals(cert.getSubject().getEncoded(), renewed.getSubject().getEncoded());
    }
}
