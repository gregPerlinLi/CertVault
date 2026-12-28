package com.gregperlinli.certvault.oauth;

import com.gregperlinli.certvault.config.properties.McpProperties;
import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import com.gregperlinli.certvault.mcp.McpEndpointFilter;
import com.gregperlinli.certvault.security.TokenPermission;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What OAuth tokens can be issued for. A token is bound to one resource: the MCP endpoint (AI clients) or the REST
 * API (the CertVault CLI). OAuth scopes are the fine-grained API token permissions.
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Component
public class OAuthResources {

    /** The CertVault CLI, the only client known in advance */
    public static final String CLI_CLIENT_ID = "certvault-cli";

    /** Permissions used by the MCP tools */
    private static final List<TokenPermission> MCP_SCOPES = List.of(TokenPermission.SSL_READ, TokenPermission.CA_READ,
            TokenPermission.TOOLS, TokenPermission.SSL_ISSUE, TokenPermission.SSL_RENEW, TokenPermission.SSL_COMMENT,
            TokenPermission.SSL_PRIVKEY);

    /** Everything but CA private keys, cross-signing and unattended exports, which are left to the web UI and API tokens */
    private static final List<TokenPermission> API_SCOPES = Arrays.stream(TokenPermission.values())
            .filter(p -> p != TokenPermission.MCP && p != TokenPermission.CA_PRIVKEY
                    && p != TokenPermission.CA_CROSS && p != TokenPermission.SSL_PRIVKEY_UNATTENDED).toList();

    private final OAuthServerProperties properties;

    private final McpProperties mcpProperties;

    public OAuthResources(OAuthServerProperties properties, McpProperties mcpProperties) {
        this.properties = properties;
        this.mcpProperties = mcpProperties;
    }

    public String issuer() {
        return properties.getIssuer();
    }

    public String mcp() {
        return issuer() + McpEndpointFilter.PATH;
    }

    public String api() {
        return issuer() + "/api";
    }

    public boolean mcpAvailable() {
        return properties.isEnabled() && mcpProperties.isEnabled();
    }

    public static boolean official(String clientId) {
        return CLI_CLIENT_ID.equals(clientId);
    }

    /** Scopes a client may ask for */
    public static Set<String> scopes(boolean official) {
        return (official ? API_SCOPES : MCP_SCOPES).stream().map(TokenPermission::getValue)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * The resource a request is for
     *
     * @param clientId  client
     * @param requested the resource parameter: null, a string, or several
     * @return resource URI, or null when the client may not use the requested one
     */
    public String resolve(String clientId, Object requested) {
        String allowed = official(clientId) ? api() : mcpAvailable() ? mcp() : null;
        if ( allowed == null || requested == null || "".equals(requested) ) {
            return allowed;
        }
        return requested instanceof String s && allowed.equals(canonical(s)) ? allowed : null;
    }

    /** Scheme and host in lower case, no trailing slash */
    static String canonical(String uri) {
        try {
            URI u = URI.create(uri.trim());
            if ( u.getScheme() == null || u.getRawAuthority() == null || u.getRawFragment() != null || u.getRawQuery() != null ) {
                return null;
            }
            String path = u.getRawPath() == null ? "" : u.getRawPath().replaceAll("/+$", "");
            return u.getScheme().toLowerCase(Locale.ROOT) + "://" + u.getRawAuthority().toLowerCase(Locale.ROOT) + path;
        } catch ( IllegalArgumentException e ) {
            return null;
        }
    }

    /**
     * Challenge for unauthenticated MCP requests, from which clients discover the authorization server
     *
     * @param error OAuth error code, null when no token was sent
     */
    public String mcpChallenge(String error) {
        if ( !mcpAvailable() ) {
            return "Bearer";
        }
        return "Bearer " + (error == null ? "" : "error=\"" + error + "\", ")
                + "resource_metadata=\"" + issuer() + "/.well-known/oauth-protected-resource" + McpEndpointFilter.PATH
                + "\", scope=\"" + String.join(" ", scopes(false)) + "\"";
    }
}
