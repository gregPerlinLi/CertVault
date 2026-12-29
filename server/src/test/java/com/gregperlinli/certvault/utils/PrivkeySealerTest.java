package com.gregperlinli.certvault.utils;

import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.hpke.HPKE;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Private keys sealed for the CLI
 *
 * @author gregPerlinLi
 */
class PrivkeySealerTest {

    @Test
    void onlyTheRecipientOpensItForTheSameRequestAndCertificate() throws Exception {
        HPKE hpke = PrivkeySealer.hpke();
        AsymmetricCipherKeyPair pair = hpke.generatePrivateKey();
        byte[] pub = hpke.serializePublicKey(pair.getPublic());
        PrivkeySealer.Sealed sealed = PrivkeySealer.seal(pub, "r", "c", "key".getBytes());
        byte[] enc = Base64.getDecoder().decode(sealed.enc());
        byte[] ct = Base64.getDecoder().decode(sealed.ciphertext());
        assertArrayEquals("key".getBytes(), hpke.setupBaseR(enc, pair, PrivkeySealer.INFO).open(PrivkeySealer.aad("r", "c"), ct));
        assertThrows(Exception.class, () -> hpke.setupBaseR(enc, pair, PrivkeySealer.INFO).open(PrivkeySealer.aad("r", "other"), ct));
        assertThrows(Exception.class, () -> hpke.setupBaseR(enc, hpke.generatePrivateKey(), PrivkeySealer.INFO)
                .open(PrivkeySealer.aad("r", "c"), ct));
    }

    @Test
    void refusesWhatIsNotAKey() {
        assertNull(PrivkeySealer.publicKey(null));
        assertNull(PrivkeySealer.publicKey("???"));
        assertNull(PrivkeySealer.publicKey(Base64.getEncoder().encodeToString(new byte[31])));
        // All zero: a low order point
        assertNull(PrivkeySealer.publicKey(Base64.getEncoder().encodeToString(new byte[32])));
    }

    /** The CLI has the same test */
    @Test
    void codeIsStable() {
        byte[] key = new byte[32];
        java.util.Arrays.fill(key, (byte) 7);
        String code = PrivkeySealer.code(key, "3885be11-4084-4538-9fa0-70ffe4c4cbe0");
        assertTrue(code.matches("[2-9A-HJ-NP-Z]{4}-[2-9A-HJ-NP-Z]{4}"), code);
        assertEquals(code, PrivkeySealer.code(key, "3885be11-4084-4538-9fa0-70ffe4c4cbe0"));
        assertNotEquals(code, PrivkeySealer.code(key, "3885be11-4084-4538-9fa0-70ffe4c4cbe1"));
    }
}
