package com.gregperlinli.certvault.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Keeps the OIDC authorization request in an encrypted cookie instead of the HTTP session,
 * so the callback can land on any replica.
 * <p>
 * The cookie is AES-256-GCM encrypted and authenticated with a key every replica derives from the
 * shared JWT signing key, carries an expiry, and is bound to the {@code state} it was issued for.
 *
 * @author gregPerlinLi
 * @since 2026-12-17
 */
@Slf4j
public class CookieAuthorizationRequestRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    public static final String COOKIE_NAME = "CV_OAUTH2_REQ";

    private static final Duration TTL = Duration.ofMinutes(10);
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final JsonMapper JSON = JsonMapper.shared();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec key;
    private final boolean secure;

    /**
     * @param key    256-bit AES key shared by all replicas
     * @param secure send the cookie over HTTPS only
     */
    public CookieAuthorizationRequestRepository(byte[] key, boolean secure) {
        if ( key.length != 32 ) {
            throw new IllegalArgumentException("A 256-bit key is required");
        }
        this.key = new SecretKeySpec(key, "AES");
        this.secure = secure;
    }

    /** What is stored: enough to rebuild the request, nothing else */
    record Stored(String authorizationUri, String clientId, String redirectUri, List<String> scopes, String state,
                  Map<String, Object> additionalParameters, Map<String, Object> attributes,
                  String authorizationRequestUri, long expiresAt) {
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        String state = request.getParameter(OAuth2ParameterNames.STATE);
        if ( state == null ) {
            return null;
        }
        OAuth2AuthorizationRequest stored = read(request);
        return stored != null && state.equals(stored.getState()) ? stored : null;
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest, HttpServletRequest request,
                                         HttpServletResponse response) {
        if ( authorizationRequest == null ) {
            clear(response);
            return;
        }
        if ( !AuthorizationGrantType.AUTHORIZATION_CODE.equals(authorizationRequest.getGrantType()) ) {
            throw new IllegalArgumentException("Only the authorization code grant is supported");
        }
        Stored s = new Stored(
                authorizationRequest.getAuthorizationUri(),
                authorizationRequest.getClientId(),
                authorizationRequest.getRedirectUri(),
                new ArrayList<>(authorizationRequest.getScopes()),
                authorizationRequest.getState(),
                plain(authorizationRequest.getAdditionalParameters()),
                plain(authorizationRequest.getAttributes()),
                authorizationRequest.getAuthorizationRequestUri(),
                Instant.now().plus(TTL).getEpochSecond());
        write(response, encrypt(JSON.writeValueAsBytes(s)), TTL);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request, HttpServletResponse response) {
        OAuth2AuthorizationRequest stored = loadAuthorizationRequest(request);
        clear(response);
        return stored;
    }

    private OAuth2AuthorizationRequest read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if ( cookies == null ) {
            return null;
        }
        for (Cookie c : cookies) {
            if ( !COOKIE_NAME.equals(c.getName()) ) {
                continue;
            }
            try {
                Stored s = JSON.readValue(decrypt(c.getValue()), Stored.class);
                if ( Instant.now().getEpochSecond() > s.expiresAt() ) {
                    return null;
                }
                return OAuth2AuthorizationRequest.authorizationCode()
                        .authorizationUri(s.authorizationUri())
                        .clientId(s.clientId())
                        .redirectUri(s.redirectUri())
                        .scopes(new LinkedHashSet<>(s.scopes()))
                        .state(s.state())
                        .additionalParameters(s.additionalParameters())
                        .attributes(s.attributes())
                        .authorizationRequestUri(s.authorizationRequestUri())
                        .build();
            } catch ( Exception e ) {
                log.debug("Ignoring an invalid OIDC request cookie: {}", e.getMessage());
                return null;
            }
        }
        return null;
    }

    /** Attributes hold strings only (registration id, nonce, PKCE verifier) */
    private static Map<String, Object> plain(Map<String, Object> map) {
        Map<String, Object> out = new LinkedHashMap<>();
        map.forEach((k, v) -> {
            if ( v instanceof String || v instanceof Number || v instanceof Boolean ) {
                out.put(k, v);
            }
        });
        return out;
    }

    private String encrypt(byte[] plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(COOKIE_NAME.getBytes(StandardCharsets.US_ASCII));
            byte[] ct = cipher.doFinal(plain);
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(out);
        } catch ( Exception e ) {
            throw new IllegalStateException("Cannot encrypt the OIDC request", e);
        }
    }

    private byte[] decrypt(String value) throws Exception {
        byte[] in = Base64.getUrlDecoder().decode(value);
        if ( in.length <= IV_BYTES ) {
            throw new IllegalArgumentException("too short");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, in, 0, IV_BYTES));
        cipher.updateAAD(COOKIE_NAME.getBytes(StandardCharsets.US_ASCII));
        return cipher.doFinal(in, IV_BYTES, in.length - IV_BYTES);
    }

    private void write(HttpServletResponse response, String value, Duration maxAge) {
        // Lax: the identity provider redirects back with a top-level GET
        response.addHeader("Set-Cookie", ResponseCookie.from(COOKIE_NAME, value)
                .path("/")
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .maxAge(maxAge)
                .build().toString());
    }

    private void clear(HttpServletResponse response) {
        write(response, "", Duration.ZERO);
    }
}
