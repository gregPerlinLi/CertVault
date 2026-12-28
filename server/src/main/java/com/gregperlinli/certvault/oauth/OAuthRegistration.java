package com.gregperlinli.certvault.oauth;

import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks dynamic client registration requests. Anyone may send them, so they are small and limited per address.
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Component
public class OAuthRegistration {

    private static final int MAX_BYTES = 16 * 1024;
    private static final int MAX_REDIRECT_URIS = 10;

    private final WindowLimiter limiter = new WindowLimiter(Duration.ofHours(1));

    private final OAuthServerProperties properties;

    public OAuthRegistration(OAuthServerProperties properties) {
        this.properties = properties;
    }

    public record Request(String name, String uri, List<String> redirectUris) {
    }

    /**
     * A refused registration, with its RFC 7591 error code
     */
    public static class Rejected extends Exception {

        private final int status;
        private final String code;

        Rejected(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }

        public int status() {
            return status;
        }

        public String code() {
            return code;
        }
    }

    public Request read(HttpServletRequest request) throws IOException, Rejected {
        if ( !limiter.allow(request.getRemoteAddr(), properties.getDcr().getLimitPerHour()) ) {
            throw new Rejected(429, "temporarily_unavailable", "Too many registrations from this address.");
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
        JsonNode json;
        try {
            json = body.length > MAX_BYTES ? null : JsonMapper.shared().readTree(body);
        } catch ( RuntimeException e ) {
            json = null;
        }
        if ( json == null || !json.isObject() ) {
            throw new Rejected(400, "invalid_client_metadata", "The request must be a JSON object of at most 16 KB.");
        }
        List<String> uris = new ArrayList<>();
        json.path("redirect_uris").forEach(u -> uris.add(u.asString("")));
        if ( uris.isEmpty() || uris.size() > MAX_REDIRECT_URIS || String.join("\n", uris).length() > 4000
                || !uris.stream().allMatch(RedirectUris::acceptable) ) {
            throw new Rejected(400, "invalid_redirect_uri",
                    "Between 1 and 10 redirect URIs are needed: https, or http on a loopback address.");
        }
        return new Request(json.path("client_name").asString(""), json.path("client_uri").asString(null), uris);
    }
}
