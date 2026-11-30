package com.gregperlinli.certvault.security;

import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.exception.LoginException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Access to the currently authenticated principal
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    /**
     * Get the current principal
     *
     * @return principal
     * @throws LoginException when the request is not authenticated
     */
    public static CertVaultPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if ( authentication != null && authentication.getPrincipal() instanceof CertVaultPrincipal principal ) {
            return principal;
        }
        throw new LoginException(ResultStatusCodeConstant.UNAUTHORIZED.getResultCode(), "Not authenticated.");
    }

    /**
     * Get the current username
     *
     * @return username
     */
    public static String currentUsername() {
        return currentPrincipal().username();
    }

    /**
     * Get the current session (login record) UUID
     *
     * @return session UUID, or null when authenticated by API token
     */
    public static String currentSessionId() {
        return currentPrincipal().sessionId();
    }
}
