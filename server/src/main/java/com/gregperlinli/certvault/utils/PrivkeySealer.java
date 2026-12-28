package com.gregperlinli.certvault.utils;

import org.bouncycastle.crypto.InvalidCipherTextException;
import org.bouncycastle.crypto.hpke.HPKE;
import org.bouncycastle.crypto.hpke.HPKEContextWithEncapsulation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * Encrypts private keys for the CLI process that asked for them: HPKE (RFC 9180) in base mode with
 * DHKEM(X25519, HKDF-SHA256), HKDF-SHA256 and ChaCha20-Poly1305. The CLI implements the other side.
 *
 * @author gregPerlinLi
 * @since 2026-12-28
 */
public final class PrivkeySealer {

    static final byte[] INFO = "certvault cli privkey v1".getBytes(StandardCharsets.US_ASCII);

    /** Without letters and digits that look alike */
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private PrivkeySealer() {
    }

    /**
     * @param enc        encapsulated key, Base64
     * @param ciphertext Base64
     */
    public record Sealed(String enc, String ciphertext) {
    }

    static HPKE hpke() {
        return new HPKE(HPKE.mode_base, HPKE.kem_X25519_SHA256, HPKE.kdf_HKDF_SHA256, HPKE.aead_CHACHA20_POLY1305);
    }

    /**
     * @return the raw key, or null when it is not one
     */
    public static byte[] publicKey(String base64) {
        try {
            byte[] key = Base64.getDecoder().decode(base64 == null ? "" : base64.trim());
            if ( key.length != 32 ) {
                return null;
            }
            // Refuses points that would give a predictable secret
            hpke().setupBaseS(hpke().deserializePublicKey(key), INFO);
            return key;
        } catch ( RuntimeException e ) {
            return null;
        }
    }

    /**
     * Encrypt a key; it can only be opened as part of this request and for this certificate
     */
    public static Sealed seal(byte[] publicKey, String requestUuid, String certUuid, byte[] plaintext)
            throws InvalidCipherTextException {
        HPKE hpke = hpke();
        HPKEContextWithEncapsulation context = hpke.setupBaseS(hpke.deserializePublicKey(publicKey), INFO);
        byte[] ciphertext = context.seal(aad(requestUuid, certUuid), plaintext);
        return new Sealed(Base64.getEncoder().encodeToString(context.getEncapsulation()),
                Base64.getEncoder().encodeToString(ciphertext));
    }

    static byte[] aad(String requestUuid, String certUuid) {
        return (requestUuid + "/" + certUuid).getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Shown by the CLI, which computes it itself, and by the web UI: the same code means the same request and key.
     * 40 bits of SHA-256 over the request UUID and the public key, as {@code XXXX-XXXX}.
     */
    public static String code(byte[] publicKey, String requestUuid) {
        byte[] hash;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(requestUuid.getBytes(StandardCharsets.US_ASCII));
            hash = digest.digest(publicKey);
        } catch ( NoSuchAlgorithmException e ) {
            throw new IllegalStateException(e);
        }
        long bits = 0;
        for ( int i = 0; i < 5; i++ ) {
            bits = bits << 8 | hash[i] & 0xff;
        }
        StringBuilder code = new StringBuilder();
        for ( int i = 7; i >= 0; i-- ) {
            code.append(ALPHABET.charAt((int) (bits >>> i * 5 & 31)));
        }
        return code.insert(4, '-').toString();
    }
}
