package com.gregperlinli.certvault.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Authentication Properties
 *
 * @author gregPerlinLi
 * @version 3.0.0
 * @className {@code AuthProperties}
 * @date 2026/11/30
 */
@ConfigurationProperties(prefix = "auth")
@Data
@Component
public class AuthProperties {

    private Jwt jwt = new Jwt();

    private RefreshToken refreshToken = new RefreshToken();

    private Session session = new Session();

    private Passkey passkey = new Passkey();

    private Cors cors = new Cors();

    /**
     * Frontend path to redirect to after a successful OIDC login
     */
    private String oauthSuccessRedirect = "/";

    @Data
    public static class Jwt {
        /**
         * Token issuer
         */
        private String issuer = "certvault";

        /**
         * RSA private key (PKCS#8 PEM or Base64 DER). Auto-generated when empty.
         */
        private String privateKey;

        /**
         * RSA public key (X.509 PEM or Base64 DER). Auto-generated when empty.
         */
        private String publicKey;

        /**
         * Access token lifetime
         */
        private Duration accessTokenTtl = Duration.ofMinutes(15);
    }

    @Data
    public static class RefreshToken {
        /**
         * Refresh token lifetime
         */
        private Duration ttl = Duration.ofDays(7);

        /**
         * Refresh token cookie name
         */
        private String cookieName = "CV_REFRESH";

        /**
         * Whether to mark the refresh token cookie as Secure
         */
        private boolean cookieSecure = true;

        /**
         * SameSite attribute of the refresh token cookie
         */
        private String cookieSameSite = "Strict";

        /**
         * A rotated-out refresh token presented again within this window (e.g. concurrent tabs)
         * still yields an access token; after it, reuse revokes the whole session
         */
        private Duration reuseGrace = Duration.ofSeconds(30);
    }

    @Data
    public static class Session {
        /**
         * Days to keep records of ended sessions, counted from sign-in, 0 to keep forever
         */
        private int retentionDays = 90;

        /**
         * Cron expression of the cleanup of expired sessions
         */
        private String cleanupCron = "0 45 * * * *";
    }

    @Data
    public static class Passkey {
        /**
         * Let users sign in and confirm sensitive operations with passkeys (WebAuthn)
         */
        private boolean enabled = true;

        /**
         * Domain passkeys belong to, default: the host of the first origin. Changing it makes all passkeys unusable.
         */
        private String rpId = "";

        /**
         * Name shown by the browser
         */
        private String rpName = "CertVault";

        /**
         * Web origins passkeys may be used on, default: SERVER_BASE_URL
         */
        private List<String> origins = new ArrayList<>();
    }

    @Data
    public static class Cors {
        /**
         * Allowed origin patterns. CORS is disabled when empty.
         */
        private List<String> allowedOrigins = new ArrayList<>();
    }
}
