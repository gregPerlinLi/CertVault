package com.gregperlinli.certvault.security;

import java.io.Serial;
import java.io.Serializable;
import java.util.Set;

/**
 * Authenticated CertVault principal
 *
 * @param uid          user ID
 * @param username     username
 * @param role         user role ID
 * @param sessionId    login record UUID (null when authenticated by API token)
 * @param apiTokenUuid API token UUID (null when authenticated by access token)
 * @param scopes       granted scopes
 * @param permissions  fine-grained permissions (empty for API tokens: scopes only)
 * @param oauth        application acting for the user, null unless authenticated by an OAuth access token
 * @author gregPerlinLi
 * @since 2026-11-30
 */
public record CertVaultPrincipal(Integer uid,
                                 String username,
                                 Integer role,
                                 String sessionId,
                                 String apiTokenUuid,
                                 Set<String> scopes,
                                 Set<String> permissions,
                                 OAuthApp oauth) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * An OAuth application acting for the user
     *
     * @param authorizationId authorization the access token belongs to
     * @param clientName      application name
     * @param official        whether it is the CertVault CLI
     */
    public record OAuthApp(String authorizationId, String clientName, boolean official) implements Serializable {
    }

    public CertVaultPrincipal(Integer uid, String username, Integer role, String sessionId, String apiTokenUuid,
                              Set<String> scopes, Set<String> permissions) {
        this(uid, username, role, sessionId, apiTokenUuid, scopes, permissions, null);
    }

    /**
     * Whether a permission is granted. OAuth applications have exactly the permissions the user agreed to; API
     * tokens also have those implied by a scope that is not narrowed down.
     */
    public boolean allows(TokenPermission permission) {
        return oauth != null ? permissions.contains(permission.getValue())
                : TokenPermission.allows(scopes, permissions, permission);
    }

    /**
     * Identifies the API token or OAuth authorization, null for sign-in sessions
     */
    public String credentialId() {
        return oauth != null ? "oauth:" + oauth.authorizationId() : apiTokenUuid;
    }

    public boolean isApiToken() {
        return apiTokenUuid != null;
    }

}
