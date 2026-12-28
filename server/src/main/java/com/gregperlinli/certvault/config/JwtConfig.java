package com.gregperlinli.certvault.config;

import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.utils.RsaKeyUtils;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

/**
 * JWT signing key, encoder and decoder configuration
 *
 * @author gregPerlinLi
 * @version 3.0.0
 * @className {@code JwtConfig}
 * @date 2026/11/30
 */
@Configuration
@Slf4j
public class JwtConfig {

    private final RSAKey rsaKey;

    private final AuthProperties authProperties;

    public JwtConfig(AuthProperties authProperties) throws Exception {
        this.authProperties = authProperties;
        this.rsaKey = loadKey(authProperties.getJwt());
    }

    /**
     * Key for encrypting short-lived cookies (OIDC login state). Derived from the JWT signing key,
     * so every replica that shares the signing key also shares this one.
     */
    @Bean
    public byte[] cookieEncryptionKey() throws Exception {
        java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
        sha.update("certvault-cookie-encryption-v1".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        sha.update(rsaKey.toRSAPrivateKey().getEncoded());
        return sha.digest();
    }

    @Bean
    public JwtEncoder jwtEncoder() {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
    }

    @Bean
    public JwtDecoder jwtDecoder() throws Exception {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(rsaKey.toRSAPublicKey()).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(authProperties.getJwt().getIssuer())
        ));
        return decoder;
    }

    private static RSAKey loadKey(AuthProperties.Jwt jwt) throws Exception {
        RSAPublicKey publicKey;
        RSAPrivateKey privateKey;
        if ( RsaKeyUtils.isBlank(jwt.getPrivateKey()) ) {
            log.warn("JWT signing key is not configured (auth.jwt.private-key), " +
                    "a temporary key pair is generated. All sessions will be invalidated on restart, " +
                    "and multiple replicas will not share sessions.");
            KeyPair keyPair = generate();
            publicKey = (RSAPublicKey) keyPair.getPublic();
            privateKey = (RSAPrivateKey) keyPair.getPrivate();
        } else {
            privateKey = (RSAPrivateKey) RsaKeyUtils.parsePrivateKey(jwt.getPrivateKey());
            publicKey = (RSAPublicKey) RsaKeyUtils.publicKeyOrDerive(jwt.getPublicKey(), privateKey);
        }
        return new RSAKey.Builder(publicKey).privateKey(privateKey).keyIDFromThumbprint().build();
    }

    private static KeyPair generate() throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }
}
