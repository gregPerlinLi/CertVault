package com.gregperlinli.certvault.certificate;

import com.gregperlinli.certvault.domain.dto.InspectResultDTO;
import com.gregperlinli.certvault.domain.dto.Pkcs12DTO;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PKCS#12 (PFX) inspection; fixtures made with OpenSSL 3: leaf (RSA) + intermediate + root
 *
 * @author gregPerlinLi
 */
class Pkcs12InspectTest {

    private static final String PASSWORD = "S3cret!";

    private static String b64(String name) throws Exception {
        return Base64.getEncoder().encodeToString(
                Pkcs12InspectTest.class.getResourceAsStream("/pfx/" + name).readAllBytes());
    }

    private static Pkcs12DTO inspect(String name, String password) throws Exception {
        InspectResultDTO r = CertAnalyzer.inspect(b64(name), password, PlatformCaLookup.NONE);
        assertEquals("PKCS12", r.getType());
        return r.getPkcs12();
    }

    @Test
    void asksForThePassword() throws Exception {
        Pkcs12DTO p = inspect("modern.pfx", null);
        assertTrue(p.getPasswordRequired());
        assertFalse(p.getWrongPassword());
        assertNull(p.getChain());
        assertTrue(p.getKeys().isEmpty());
    }

    @Test
    void reportsAWrongPassword() throws Exception {
        Pkcs12DTO p = inspect("modern.pfx", "nope");
        assertFalse(p.getPasswordRequired());
        assertTrue(p.getWrongPassword());
    }

    @Test
    void readsKeysAndCertificatesTogether() throws Exception {
        Pkcs12DTO p = inspect("modern.pfx", PASSWORD);
        assertFalse(p.getPasswordRequired());
        assertFalse(p.getLegacy());
        assertEquals("SHA-256", p.getMacAlgorithm());
        assertTrue(p.getEncryption().getFirst().startsWith("PBES2 (AES-256-CBC"));
        assertEquals("COMPLETE", p.getChain().getStatus());
        assertEquals(3, p.getChain().getChain().size());
        assertEquals(1, p.getKeys().size());
        Pkcs12DTO.Key key = p.getKeys().getFirst();
        assertEquals("www.example.test", key.getFriendlyName());
        // The key belongs to the leaf, which is the first chain entry
        assertEquals(p.getChain().getChain().getFirst().getInputIndex(), key.getCertificateIndex());
        assertEquals("RSA", key.getDetails().getAlgorithm());
    }

    @Test
    void flagsLegacyProtection() throws Exception {
        Pkcs12DTO p = inspect("legacy.pfx", PASSWORD);
        assertTrue(p.getLegacy());
        assertEquals("SHA-1", p.getMacAlgorithm());
        assertEquals(1, p.getKeys().size());
    }

    @Test
    void opensAnEmptyPasswordWithoutAsking() throws Exception {
        Pkcs12DTO p = inspect("nopass.pfx", null);
        assertFalse(p.getPasswordRequired());
        assertEquals(1, p.getKeys().size());
        assertEquals(0, p.getKeys().getFirst().getCertificateIndex());
    }

    @Test
    void readsUnprotectedFiles() throws Exception {
        Pkcs12DTO p = inspect("plain.pfx", null);
        assertNull(p.getMacAlgorithm());
        assertTrue(p.getEncryption().isEmpty());
        assertEquals(1, p.getKeys().size());
    }

    @Test
    void readsCertificateOnlyFiles() throws Exception {
        Pkcs12DTO p = inspect("certonly.pfx", PASSWORD);
        assertTrue(p.getKeys().isEmpty());
        assertEquals(3, p.getChain().getChain().size());
    }

    @Test
    void rejectsTruncatedFiles() throws Exception {
        byte[] raw = Base64.getDecoder().decode(b64("modern.pfx"));
        byte[] cut = java.util.Arrays.copyOf(raw, raw.length / 2);
        assertThrows(ParamValidateException.class,
                () -> CertAnalyzer.inspect(Base64.getEncoder().encodeToString(cut), PASSWORD, PlatformCaLookup.NONE));
    }
}
