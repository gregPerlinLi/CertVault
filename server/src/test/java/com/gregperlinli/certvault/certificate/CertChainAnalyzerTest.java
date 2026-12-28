package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.dto.CertChainDTO;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.util.io.pem.PemObject;
import org.bouncycastle.util.io.pem.PemWriter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.util.Base64;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Certificate chain analysis
 *
 * @author gregPerlinLi
 */
class CertChainAnalyzerTest {

    private static KeyPair rootKey;
    private static KeyPair intKey;
    private static String root;
    private static String intermediate;
    private static String leaf;
    private static String other;

    @BeforeAll
    static void setUp() throws Exception {
        Security.addProvider(new BouncyCastleProvider());
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(256);
        rootKey = gen.generateKeyPair();
        intKey = gen.generateKeyPair();
        KeyPair leafKey = gen.generateKeyPair();
        KeyPair otherKey = gen.generateKeyPair();
        root = pem(cert("CN=Test Root", "CN=Test Root", rootKey, rootKey, true, 1));
        intermediate = pem(cert("CN=Test Int", "CN=Test Root", intKey, rootKey, true, 2));
        leaf = pem(cert("CN=a.example", "CN=Test Int", leafKey, intKey, false, 3));
        other = pem(cert("CN=Other Root", "CN=Other Root", otherKey, otherKey, true, 4));
    }

    private static X509CertificateHolder cert(String subject, String issuer, KeyPair subjectKey,
                                              KeyPair issuerKey, boolean ca, int serial) throws Exception {
        long now = System.currentTimeMillis();
        X509v3CertificateBuilder b = new JcaX509v3CertificateBuilder(new X500Name(issuer), BigInteger.valueOf(serial),
                new Date(now - 60_000), new Date(now + 86_400_000L), new X500Name(subject), subjectKey.getPublic());
        b.addExtension(Extension.basicConstraints, true, new BasicConstraints(ca));
        return b.build(new JcaContentSignerBuilder("SHA256withECDSA").setProvider("BC").build(issuerKey.getPrivate()));
    }

    private static String pem(X509CertificateHolder holder) throws Exception {
        StringWriter sw = new StringWriter();
        try (PemWriter w = new PemWriter(sw)) {
            w.writeObject(new PemObject("CERTIFICATE", holder.getEncoded()));
        }
        return sw.toString();
    }

    private static CertChainDTO analyze(String... pems) throws Exception {
        return CertAnalyzer.analyzeChain(Base64.getEncoder().encodeToString(
                String.join("", pems).getBytes(StandardCharsets.UTF_8)));
    }

    private static List<String> cns(CertChainDTO dto) {
        return dto.getChain().stream().map(c -> c.getDetails().getSubject().getLast().value()).toList();
    }

    @Test
    void ordersShuffledChainFromLeafToRoot() throws Exception {
        CertChainDTO dto = analyze(root, leaf, intermediate);
        assertEquals("COMPLETE", dto.getStatus());
        assertEquals(List.of("a.example", "Test Int", "Test Root"), cns(dto));
        assertEquals(List.of(1, 2, 0), dto.getChain().stream().map(CertChainDTO.ChainCert::getInputIndex).toList());
        assertTrue(dto.getChain().getLast().getSelfSigned());
        assertTrue(dto.getChain().stream().allMatch(c -> Boolean.TRUE.equals(c.getSignatureValid())));
        assertTrue(dto.getUnrelated().isEmpty());
    }

    @Test
    void reportsMissingRoot() throws Exception {
        CertChainDTO dto = analyze(leaf, intermediate);
        assertEquals("INCOMPLETE", dto.getStatus());
        assertNull(dto.getChain().getLast().getSignatureValid());
    }

    @Test
    void reportsBrokenSignature() throws Exception {
        // Same issuer name, different key
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(256);
        String fakeRoot = pem(cert("CN=Test Root", "CN=Test Root", gen.generateKeyPair(), rootKey, true, 9));
        CertChainDTO dto = analyze(leaf, intermediate, fakeRoot);
        assertEquals("BROKEN", dto.getStatus());
    }

    @Test
    void separatesUnrelatedAndDuplicates() throws Exception {
        CertChainDTO dto = analyze(leaf, intermediate, root, other, leaf);
        assertEquals("COMPLETE", dto.getStatus());
        assertEquals(3, dto.getChain().size());
        assertEquals(1, dto.getUnrelated().size());
        assertEquals(1, dto.getDuplicates());
    }

    @Test
    void completesFromTrustStore() throws Exception {
        // A real public chain without its root: github.com <- Sectigo DV E36 (root E46 is in cacerts)
        String pem = new String(CertChainAnalyzerTest.class.getResourceAsStream("/chain/github.pem").readAllBytes(),
                StandardCharsets.UTF_8);
        CertChainDTO dto = analyze(pem);
        assertTrue(dto.getRootTrusted(), "root should be completed from cacerts");
        assertEquals("COMPLETE", dto.getStatus());
        CertChainDTO.ChainCert top = dto.getChain().getLast();
        assertEquals("TRUST_STORE", top.getSource());
        assertNull(top.getInputIndex());
        assertTrue(top.getSelfSigned());
    }

    /** A lookup over the test root and intermediate, accessible or not */
    private static PlatformCaLookup platform(boolean accessible) throws Exception {
        List<X509CertificateHolder> cas = List.of(holder(root), holder(intermediate));
        return new PlatformCaLookup() {
            private Match m(X509CertificateHolder c) {
                return new Match(c, accessible
                        ? new CertChainDTO.PlatformCa(true, "uuid-" + c.getSerialNumber(), "QA CA", true)
                        : new CertChainDTO.PlatformCa(false, null, null, null));
            }

            @Override
            public Match findIssuer(X509CertificateHolder cert) {
                return cas.stream().filter(c -> c.getSubject().equals(cert.getIssuer())
                        && CertAnalyzer.verifySignature(cert, c)).findFirst().map(this::m).orElse(null);
            }

            @Override
            public Match identify(X509CertificateHolder cert) {
                return cas.stream().filter(cert::equals).findFirst().map(this::m).orElse(null);
            }
        };
    }

    private static X509CertificateHolder holder(String pem) throws Exception {
        return new X509CertificateHolder(new org.bouncycastle.util.io.pem.PemReader(new java.io.StringReader(pem))
                .readPemObject().getContent());
    }

    private static CertChainDTO analyzeWith(PlatformCaLookup lookup, String... pems) throws Exception {
        return CertAnalyzer.analyzeChain(Base64.getEncoder().encodeToString(
                String.join("", pems).getBytes(StandardCharsets.UTF_8)), lookup);
    }

    @Test
    void completesFromPlatformCas() throws Exception {
        CertChainDTO dto = analyzeWith(platform(true), leaf);
        assertEquals("COMPLETE", dto.getStatus());
        assertTrue(dto.getRootPlatform());
        assertFalse(dto.getRootTrusted());
        assertEquals(List.of("INPUT", "PLATFORM", "PLATFORM"),
                dto.getChain().stream().map(CertChainDTO.ChainCert::getSource).toList());
        assertEquals("QA CA", dto.getChain().getLast().getPlatformCa().getComment());
    }

    @Test
    void marksSuppliedPlatformCas() throws Exception {
        CertChainDTO dto = analyzeWith(platform(true), leaf, intermediate);
        assertEquals(List.of("INPUT", "PLATFORM_MATCH", "PLATFORM"),
                dto.getChain().stream().map(CertChainDTO.ChainCert::getSource).toList());
        assertNull(dto.getChain().getFirst().getPlatformCa());
    }

    @Test
    void hidesInaccessiblePlatformCas() throws Exception {
        CertChainDTO dto = analyzeWith(platform(false), leaf);
        CertChainDTO.PlatformCa ca = dto.getChain().getLast().getPlatformCa();
        assertFalse(ca.getAccessible());
        assertNull(ca.getUuid());
        assertNull(ca.getComment());
        assertTrue(dto.getRootPlatform());
    }

    @Test
    void privateRootIsNotTrusted() throws Exception {
        CertChainDTO dto = analyze(leaf, intermediate, root);
        assertFalse(dto.getRootTrusted());
        assertEquals("INPUT", dto.getChain().getLast().getSource());
    }

    @Test
    void inspectDetectsType() throws Exception {
        assertEquals("CERTIFICATE", inspect(leaf).getType());
        assertEquals("CHAIN", inspect(leaf + intermediate).getType());
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(256);
        StringWriter sw = new StringWriter();
        try (PemWriter w = new PemWriter(sw)) {
            w.writeObject(new PemObject("PRIVATE KEY", gen.generateKeyPair().getPrivate().getEncoded()));
        }
        assertEquals("PRIVATE_KEY", inspect(sw.toString()).getType());
        // DER certificate
        byte[] der = new org.bouncycastle.util.io.pem.PemReader(new java.io.StringReader(leaf)).readPemObject().getContent();
        assertEquals("CERTIFICATE", CertAnalyzer.inspect(Base64.getEncoder().encodeToString(der)).getType());
    }

    @Test
    void invalidInputIsAParameterError() {
        assertThrows(ParamValidateException.class, () -> inspect("not a certificate"));
        assertThrows(ParamValidateException.class,
                () -> inspect("-----BEGIN CERTIFICATE-----\nAAAA\n-----END CERTIFICATE-----\n"));
        assertThrows(ParamValidateException.class,
                () -> inspect("-----BEGIN CERTIFICATE-----\nMIIB\n"));
        assertThrows(ParamValidateException.class,
                () -> CertAnalyzer.analyzeCertificate(Base64.getEncoder().encodeToString("garbage".getBytes())));
        assertThrows(ParamValidateException.class,
                () -> CertAnalyzer.analyzeCertificate("%%%"));
        assertThrows(ParamValidateException.class,
                () -> CertAnalyzer.analyzePrivkey(Base64.getEncoder().encodeToString(leaf.getBytes())));
    }

    private static com.gregperlinli.certvault.domain.dto.InspectResultDTO inspect(String text) throws Exception {
        return CertAnalyzer.inspect(Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsEmptyAndGarbage() {
        assertThrows(ParamValidateException.class, () -> analyze("hello"));
        assertThrows(ParamValidateException.class,
                () -> analyze("-----BEGIN CERTIFICATE-----\nAAAA\n-----END CERTIFICATE-----\n"));
    }
}
