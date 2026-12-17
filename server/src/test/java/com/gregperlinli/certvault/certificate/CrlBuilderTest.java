package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.entities.CaGenRequest;
import com.gregperlinli.certvault.domain.entities.GenResponse;
import com.gregperlinli.certvault.utils.CertUtils;
import org.bouncycastle.asn1.x509.*;
import org.bouncycastle.cert.X509CRLEntryHolder;
import org.bouncycastle.cert.X509CRLHolder;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigInteger;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CRLs follow RFC 5280 §5 and are signed by the CA with every supported key type
 *
 * @author gregPerlinLi
 */
class CrlBuilderTest {

    private static GenResponse ca(String algorithm, int keySize) {
        return CaGenerator.generateCaCertificate(new CaGenRequest().setAlgorithm(algorithm).setKeySize(keySize)
                .setCountry("CN").setProvince("GD").setCity("GZ").setOrganization("CV").setOrganizationalUnit("QA")
                .setCommonName("CRL Test CA").setExpiry(3650).setComment("t"));
    }

    @ParameterizedTest
    @CsvSource({"RSA,2048", "EC,384", "Ed25519,256"})
    void signsAValidCrl(String algorithm, int keySize) throws Exception {
        GenResponse ca = ca(algorithm, keySize);
        X509CertificateHolder caCert = CertUtils.parseCertificate(ca.getCert());
        long now = System.currentTimeMillis() / 1000 * 1000;
        Date thisUpdate = new Date(now);
        Date nextUpdate = new Date(now + 7L * 86_400_000);
        byte[] der = CrlBuilder.build(caCert, CertUtils.parsePrivateKey(ca.getPrivkey()), 42, thisUpdate, nextUpdate,
                List.of(new CrlBuilder.Entry(BigInteger.valueOf(0x1234), thisUpdate, 0, null),
                        new CrlBuilder.Entry(new BigInteger("abcdef0123456789", 16), thisUpdate, 1, new Date(now - 3_600_000))));

        X509CRLHolder crl = new X509CRLHolder(der);
        assertTrue(crl.isSignatureValid(new JcaContentVerifierProviderBuilder().setProvider("BC").build(caCert)));
        assertEquals(caCert.getSubject(), crl.getIssuer());
        assertEquals(thisUpdate, crl.getThisUpdate());
        assertEquals(nextUpdate, crl.getNextUpdate());
        assertEquals(BigInteger.valueOf(42), CRLNumber.getInstance(crl.getExtension(Extension.cRLNumber).getParsedValue()).getCRLNumber());
        // AKI equals the CA's SKI, like the AKI in the certificates it issues
        assertArrayEquals(
                SubjectKeyIdentifier.getInstance(caCert.getExtension(Extension.subjectKeyIdentifier).getParsedValue()).getKeyIdentifier(),
                AuthorityKeyIdentifier.getInstance(crl.getExtension(Extension.authorityKeyIdentifier).getParsedValue()).getKeyIdentifierOctets());

        X509CRLEntryHolder unspecified = crl.getRevokedCertificate(BigInteger.valueOf(0x1234));
        assertNotNull(unspecified);
        assertNull(unspecified.getExtensions(), "reason 0 is written without a reasonCode extension");
        X509CRLEntryHolder compromised = crl.getRevokedCertificate(new BigInteger("abcdef0123456789", 16));
        assertEquals(CRLReason.keyCompromise,
                CRLReason.getInstance(compromised.getExtensions().getExtension(Extension.reasonCode).getParsedValue()).getValue().intValue());
        assertNotNull(compromised.getExtensions().getExtension(Extension.invalidityDate));
        assertNull(crl.getRevokedCertificate(BigInteger.TEN));
    }

    @Test
    void emptyCrlIsValid() throws Exception {
        GenResponse ca = ca("RSA", 2048);
        X509CertificateHolder caCert = CertUtils.parseCertificate(ca.getCert());
        Date now = new Date();
        X509CRLHolder crl = new X509CRLHolder(CrlBuilder.build(caCert, CertUtils.parsePrivateKey(ca.getPrivkey()), 1,
                now, new Date(now.getTime() + 86_400_000), List.of()));
        assertTrue(crl.getRevokedCertificates().isEmpty());
        assertTrue(crl.isSignatureValid(new JcaContentVerifierProviderBuilder().setProvider("BC").build(caCert)));
    }

    @Test
    void hexMatchesTheCrlSerial() {
        assertEquals("abcdef", CrlBuilder.hex(new BigInteger("00abcdef", 16)));
        assertEquals(new BigInteger("abcdef", 16), new BigInteger(CrlBuilder.hex(new BigInteger("abcdef", 16)), 16));
    }
}
