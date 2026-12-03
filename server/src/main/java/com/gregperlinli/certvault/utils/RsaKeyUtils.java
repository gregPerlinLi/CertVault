package com.gregperlinli.certvault.utils;

import org.bouncycastle.asn1.pkcs.RSAPrivateKey;
import org.bouncycastle.asn1.pkcs.RSAPublicKey;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPrivateCrtKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parse RSA keys given in configuration.
 * <p>
 * Accepted forms: PEM (PKCS#8 / PKCS#1 private key, X.509 / PKCS#1 public key),
 * a Base64 encoded PEM file, or Base64 encoded DER.
 *
 * @author gregPerlinLi
 * @version 3.0.13
 * @className {@code RsaKeyUtils}
 * @date 2026/12/03
 */
public final class RsaKeyUtils {

    private static final Pattern PEM = Pattern.compile("-----BEGIN ([A-Z ]+)-----([^-]*)-----END \\1-----");

    private RsaKeyUtils() {
    }

    public static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * Parse an RSA private key
     *
     * @param text configured key
     * @return private key
     * @throws GeneralSecurityException if the key is invalid
     */
    public static PrivateKey parsePrivateKey(String text) throws GeneralSecurityException {
        Der der = decode(text);
        KeyFactory factory = KeyFactory.getInstance("RSA");
        if ( "RSA PRIVATE KEY".equals(der.type) ) {
            return fromPkcs1(factory, der.bytes);
        }
        try {
            return factory.generatePrivate(new PKCS8EncodedKeySpec(der.bytes));
        } catch ( InvalidKeySpecException e ) {
            if ( der.type != null ) {
                throw e;
            }
            return fromPkcs1(factory, der.bytes);
        }
    }

    /**
     * Parse an RSA public key
     *
     * @param text configured key
     * @return public key
     * @throws GeneralSecurityException if the key is invalid
     */
    public static PublicKey parsePublicKey(String text) throws GeneralSecurityException {
        Der der = decode(text);
        KeyFactory factory = KeyFactory.getInstance("RSA");
        if ( "RSA PUBLIC KEY".equals(der.type) ) {
            RSAPublicKey key = RSAPublicKey.getInstance(der.bytes);
            return factory.generatePublic(new RSAPublicKeySpec(key.getModulus(), key.getPublicExponent()));
        }
        return factory.generatePublic(new X509EncodedKeySpec(der.bytes));
    }

    /**
     * Derive the public key of an RSA private key
     *
     * @param privateKey private key
     * @return public key
     * @throws GeneralSecurityException if the private key has no public exponent
     */
    public static PublicKey derivePublicKey(PrivateKey privateKey) throws GeneralSecurityException {
        if ( !(privateKey instanceof RSAPrivateCrtKey crt) ) {
            throw new InvalidKeySpecException("Cannot derive the public key: the private key has no public exponent.");
        }
        return KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(crt.getModulus(), crt.getPublicExponent()));
    }

    /**
     * The configured public key, or the one derived from the private key when not configured
     *
     * @param publicKeyText  configured public key, may be blank
     * @param privateKey     parsed private key
     * @return public key
     * @throws GeneralSecurityException if the key is invalid
     */
    public static PublicKey publicKeyOrDerive(String publicKeyText, PrivateKey privateKey) throws GeneralSecurityException {
        return isBlank(publicKeyText) ? derivePublicKey(privateKey) : parsePublicKey(publicKeyText);
    }

    private static PrivateKey fromPkcs1(KeyFactory factory, byte[] der) throws GeneralSecurityException {
        RSAPrivateKey key;
        try {
            key = RSAPrivateKey.getInstance(der);
        } catch ( RuntimeException e ) {
            throw new InvalidKeySpecException("Not an RSA private key.", e);
        }
        return factory.generatePrivate(new RSAPrivateCrtKeySpec(
                key.getModulus(), key.getPublicExponent(), key.getPrivateExponent(),
                key.getPrime1(), key.getPrime2(), key.getExponent1(), key.getExponent2(), key.getCoefficient()));
    }

    private record Der(String type, byte[] bytes) {
    }

    private static Der decode(String text) throws InvalidKeySpecException {
        if ( isBlank(text) ) {
            throw new InvalidKeySpecException("The key is empty.");
        }
        try {
            Matcher pem = PEM.matcher(text);
            if ( pem.find() ) {
                return new Der(pem.group(1), Base64.getMimeDecoder().decode(pem.group(2)));
            }
            byte[] decoded = Base64.getMimeDecoder().decode(text.trim());
            String inner = new String(decoded, StandardCharsets.US_ASCII);
            if ( inner.contains("-----BEGIN") ) {
                // Base64 encoded PEM file
                return decode(inner);
            }
            return new Der(null, decoded);
        } catch ( IllegalArgumentException e ) {
            throw new InvalidKeySpecException("The key is not valid PEM or Base64.", e);
        }
    }
}
