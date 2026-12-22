package com.gregperlinli.certvault.config.properties;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;

/**
 * MCP (Model Context Protocol) endpoint properties
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@ConfigurationProperties(prefix = "mcp")
@Data
@Component
public class McpProperties {

    public static final String STATELESS = "stateless";
    public static final String MODERN = "modern";

    /**
     * Serve the MCP endpoint at /mcp
     */
    private boolean enabled = false;

    /**
     * stateless (MCP 2025 revisions) or modern (the 2026-07-28 revision)
     */
    private String protocol = STATELESS;

    /**
     * Requests per API token and minute on each replica
     */
    private int rateLimitPerMinute = 60;

    /**
     * Certificate issuing and renewing calls per API token and minute on each replica
     */
    private int issueRateLimitPerMinute = 10;

    /**
     * Lifetime of one-time private key download links
     */
    private Duration privkeyLinkTtl = Duration.ofMinutes(10);

    /**
     * Seals the multi round-trip state of the modern protocol; the same on every replica
     */
    private String requestStateSecret = "";

    @PostConstruct
    void validate() {
        String p = protocol == null ? "" : protocol.trim().toLowerCase(Locale.ROOT);
        if ( !STATELESS.equals(p) && !MODERN.equals(p) ) {
            throw new IllegalStateException("mcp.protocol must be stateless or modern, not: " + protocol);
        }
        protocol = p;
        if ( privkeyLinkTtl == null || privkeyLinkTtl.isNegative() || privkeyLinkTtl.isZero()
                || privkeyLinkTtl.compareTo(Duration.ofDays(1)) > 0 ) {
            throw new IllegalStateException("mcp.privkey-link-ttl must be between 1s and 1d.");
        }
    }
}
