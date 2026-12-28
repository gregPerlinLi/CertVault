package com.gregperlinli.certvault.config.properties;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * OAuth 2.1 authorization server properties
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@ConfigurationProperties(prefix = "oauth-server")
@Data
@Component
public class OAuthServerProperties {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

    /**
     * Serve the authorization server endpoints
     */
    private boolean enabled = false;

    /**
     * Public URL of this server, without a path
     */
    private String issuer = "";

    private Duration accessTokenTtl = Duration.ofHours(1);

    /**
     * Lifetime of a refresh token, counted again from every use
     */
    private Duration refreshTokenTtl = Duration.ofDays(30);

    /**
     * Lifetime of requests waiting for the user: consent page and device codes
     */
    private Duration requestTtl = Duration.ofMinutes(10);

    private Cimd cimd = new Cimd();

    private Dcr dcr = new Dcr();

    /**
     * Client ID Metadata Documents
     */
    @Data
    public static class Cimd {

        private boolean enabled = true;

        /**
         * Host names documents may be fetched from, empty for any public host
         */
        private List<String> allowedHosts = List.of();
    }

    /**
     * Dynamic Client Registration
     */
    @Data
    public static class Dcr {

        private boolean enabled = true;

        /**
         * Registrations per IP address and hour on each replica
         */
        private int limitPerHour = 20;

        /**
         * Registered clients without any authorization are deleted after this time
         */
        private Duration unusedTtl = Duration.ofDays(7);
    }

    @PostConstruct
    void validate() {
        issuer = issuer == null ? "" : issuer.trim().replaceAll("/+$", "");
        if ( !enabled ) {
            return;
        }
        URI uri;
        try {
            uri = URI.create(issuer);
        } catch ( IllegalArgumentException e ) {
            throw new IllegalStateException("The OAuth server needs a valid SERVER_BASE_URL, not: " + issuer);
        }
        if ( uri.getHost() == null || uri.getQuery() != null || uri.getFragment() != null
                || (uri.getPath() != null && !uri.getPath().isEmpty()) ) {
            throw new IllegalStateException("The OAuth server needs SERVER_BASE_URL to be the public address of this "
                    + "server without a path, e.g. https://certvault.example.com, not: " + issuer);
        }
        boolean local = LOCAL_HOSTS.contains(uri.getHost());
        if ( !"https".equals(uri.getScheme()) && !("http".equals(uri.getScheme()) && local) ) {
            throw new IllegalStateException("The OAuth server needs an https SERVER_BASE_URL (http only on localhost), not: "
                    + issuer);
        }
        positive("access-token-ttl", accessTokenTtl);
        positive("refresh-token-ttl", refreshTokenTtl);
        positive("request-ttl", requestTtl);
    }

    private static void positive(String name, Duration value) {
        if ( value == null || value.isNegative() || value.isZero() ) {
            throw new IllegalStateException("oauth-server." + name + " must be positive.");
        }
    }
}
