package com.gregperlinli.certvault.utils;

import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.exception.EncryptAndDecodeException;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import java.io.ByteArrayOutputStream;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Security;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Encrypt and Decrypt Utils
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code CertUtils}
 * @date 2025/3/15 14:04
 */
@Component
@Slf4j
public class EncryptAndDecryptUtils {

    @Value("${encrypt.rsa.key.public-key}")
    private String injectPublicKeyString;

    @Value("${encrypt.rsa.key.private-key}")
    private String injectPrivateKeyString;

    private static String publicKeyString;

    private static String privateKeyString;

    /**
     * Built-in default key used by versions before 3.0.0 when no key was configured.
     * Only used to read data encrypted with it; see {@code LegacyPrivkeyMigrator}.
     */
    private static final String LEGACY_PRIVATE_KEY = "MIICdwIBADANBgkqhkiG9w0BAQEFAASCAmEwggJdAgEAAoGBAKeP/gLKO8k1+q0Hkmw+c5Zv/KUb8EvnyF2x8pabDNQSZrViJtHUljMuck8hICKZ44GbuwZJpK7h7nzarN661Jm3NNQ0Yj2TyB8ci1hnILDK95ioEbpzd0bhc5Br8Z7ylSjbN/X1m+CEEvciO+FHMu59+Y9n06TxSeEGU8ZHKvWdAgMBAAECgYAZLyEkVjTqJvzIKM0vC6vfvnEgd7SEFBAfVPF7BU7GSQW62UewXd09UAvKLNZhnPN+tWNErKjdyANKLKuyxi3Rtexf9CCrp7JWo7poYpOPfZ80e1UINU3HlIfWDQxD12ppy7VobblepA2tFjx12QrAs+42ygqt78khDa15sc3nWQJBAOmJlITXuqwoXX/8QXXhdEvgyVTg2tk4ySWS5/0Jtn2JFFZ0o2Q8oe2yc1TPsmzQOPImxVXbMiBDTLasB0Ivh2sCQQC3recmttsNhHVNuwJv0alPqmClb3gM3BITbTIoDKJy6M5yYgNSRiD5Vo6d0io9ZCvVjwqEtBiEBB1PBIvWkyEXAkEA4bc1sseHBsnkxMScyEBl1MioDr9dBkIaN5SrYCe5F9Abtgv5t/HaWBD342ry+rSttW2/oOHAquohBRVz1oZ1jQJAdtbbMV8phytmQe52+yXpp5OSiDcAs0FHqK4Dv4m9KR+bQsJLZ9Xby7bG+zFZBvNisP+lTIrBOdj3pYJJf4Ed7QJBAL+LiUx9TE9+M2H0PjxDPtIhIsQfz91VB8VbAtS+p5i2abfTKwv4Aq5ClcinRyQE0OkUzUvju7nsfCqHy32GNtw=";

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    @PostConstruct
    public void init() {
        publicKeyString = injectPublicKeyString;
        privateKeyString = injectPrivateKeyString;
        try {
            getPublicKeyFromBase64(publicKeyString);
            getPrivateKeyFromBase64(privateKeyString);
        } catch (Exception e) {
            throw new IllegalStateException("Invalid encryption key configuration (encrypt.rsa.key.*). "
                    + "Please provide valid BASE64 encoded RSA keys via SPRING_RSA_PUBLIC_KEY / SPRING_RSA_PRIVATE_KEY.", e);
        }
    }

    /**
     * Encrypt plain text
     *
     * @param plainText to be encrypted
     * @return to be decrypted
     * @throws Exception if there is an error
     */
    public static String encrypt(String plainText) throws Exception {
        try {
            PublicKey publicKey = getPublicKeyFromBase64(publicKeyString);
            Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding", "BC");
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            byte[] plainBytes = plainText.getBytes();
            int blockSize = cipher.getBlockSize();
            int outputSize = cipher.getOutputSize(blockSize);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            int offSet = 0;
            byte[] cache;
            int i = 0;
            // 对数据分段加密
            while (plainBytes.length - offSet > 0) {
                if (plainBytes.length - offSet > blockSize) {
                    cache = cipher.doFinal(plainBytes, offSet, blockSize);
                } else {
                    cache = cipher.doFinal(plainBytes, offSet, plainBytes.length - offSet);
                }
                out.write(cache, 0, cache.length);
                i++;
                offSet = i * blockSize;
            }
            byte[] encryptedData = out.toByteArray();
            out.close();
            return Base64.getEncoder().encodeToString(encryptedData);
        } catch (Exception e) {
            throw new EncryptAndDecodeException(ResultStatusCodeConstant.FAILED.getResultCode(), e.getMessage());
        }
    }

    /**
     * Decrypt encrypted text
     *
     * @param encryptedText to be decrypted
     * @return to be decrypted
     * @throws Exception if there is an error
     */
    public static String decrypt(String encryptedText) throws Exception {
        try {
            return decrypt(encryptedText, privateKeyString);
        } catch (GeneralSecurityException | RuntimeException e) {
            if ( LEGACY_PRIVATE_KEY.equals(privateKeyString) ) {
                throw e;
            }
            try {
                return decrypt(encryptedText, LEGACY_PRIVATE_KEY);
            } catch (Exception ignored) {
                throw e;
            }
        }
    }

    /**
     * Whether the text can only be decrypted with the pre-3.0.0 built-in key
     *
     * @param encryptedText encrypted text
     * @return true if the configured key fails and the legacy key works
     */
    public static boolean isLegacyEncrypted(String encryptedText) {
        if ( LEGACY_PRIVATE_KEY.equals(privateKeyString) ) {
            return false;
        }
        try {
            decrypt(encryptedText, privateKeyString);
            return false;
        } catch (Exception e) {
            try {
                decrypt(encryptedText, LEGACY_PRIVATE_KEY);
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    private static String decrypt(String encryptedText, String base64PrivateKey) throws Exception {
        PrivateKey privateKey = getPrivateKeyFromBase64(base64PrivateKey);
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding", "BC");
        cipher.init(Cipher.DECRYPT_MODE, privateKey);
        byte[] encryptedBytes = Base64.getDecoder().decode(encryptedText);
        int blockSize = cipher.getBlockSize();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int offSet = 0;
        byte[] cache;
        int i = 0;
        // 对数据分段解密
        while (encryptedBytes.length - offSet > 0) {
            if (encryptedBytes.length - offSet > blockSize) {
                cache = cipher.doFinal(encryptedBytes, offSet, blockSize);
            } else {
                cache = cipher.doFinal(encryptedBytes, offSet, encryptedBytes.length - offSet);
            }
            out.write(cache, 0, cache.length);
            i++;
            offSet = i * blockSize;
        }
        byte[] decryptedData = out.toByteArray();
        out.close();
        return new String(decryptedData);
    }

    /**
     * Get public key from base64
     *
     * @param base64PublicKey public key in base64
     * @return public key
     * @throws Exception if there is an error
     */
    private static PublicKey getPublicKeyFromBase64(String base64PublicKey) throws Exception {
        byte[] decodedKey = Base64.getDecoder().decode(base64PublicKey);
        X509EncodedKeySpec keySpec = new X509EncodedKeySpec(decodedKey);
        KeyFactory keyFactory = KeyFactory.getInstance("RSA", "BC");
        return keyFactory.generatePublic(keySpec);
    }

    /**
     * Get private key from base64
     *
     * @param base64PrivateKey private key in base64
     * @return private key
     * @throws Exception if there is an error
     */
    private static PrivateKey getPrivateKeyFromBase64(String base64PrivateKey) throws Exception {
        byte[] decodedKey = Base64.getDecoder().decode(base64PrivateKey);
        PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(decodedKey);
        KeyFactory keyFactory = KeyFactory.getInstance("RSA", "BC");
        return keyFactory.generatePrivate(keySpec);
    }
}