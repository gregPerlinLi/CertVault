package com.gregperlinli.certvault.utils;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Authentication Utils
 *
 * @author gregPerlinLi
 * @version 3.0.0
 * @className {@code AuthUtils}
 * @date 2025/3/3 21:12
 */
public class AuthUtils {

    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public static String encryptPassword(String password) {
        return PASSWORD_ENCODER.encode(password);
    }

    public static boolean matchesPassword(String rawPassword, String encryptedPassword) {
        if ( rawPassword == null || encryptedPassword == null || encryptedPassword.isEmpty() ) {
            return false;
        }
        return PASSWORD_ENCODER.matches(rawPassword, encryptedPassword);
    }

    public static String roleIdToRoleName(Integer roleId) {
        if ( roleId == null ) {
            return "GUEST";
        }
        return switch (roleId) {
            case 1 -> "USER";
            case 2 -> "ADMIN";
            case 3 -> "SUPERADMIN";
            default -> "GUEST";
        };
    }

    /**
     * Generate a URL-safe random token
     *
     * @param bytes number of random bytes
     * @return random token
     */
    public static String randomToken(int bytes) {
        byte[] buf = new byte[bytes];
        SECURE_RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    /**
     * SHA-256 hash of a high-entropy token, hex encoded
     *
     * @param token token
     * @return hash
     */
    public static String sha256(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))
            );
        } catch ( NoSuchAlgorithmException e ) {
            throw new IllegalStateException(e);
        }
    }

}
