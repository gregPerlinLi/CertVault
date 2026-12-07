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
 * @author gregPerlinLi
 * @since 2026-11-30
 */
public record CertVaultPrincipal(Integer uid,
                                 String username,
                                 Integer role,
                                 String sessionId,
                                 String apiTokenUuid,
                                 Set<String> scopes) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public boolean isApiToken() {
        return apiTokenUuid != null;
    }

}
