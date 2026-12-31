package com.gregperlinli.certvault.security;

import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

/**
 * OIDC / OAuth2 login result handlers.
 * <p>
 * On success, a CertVault session is started: the refresh token is set as a cookie and the
 * browser is redirected to the frontend, which obtains an access token through {@code /auth/refresh}.
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Component
@Slf4j
public class OAuth2LoginHandlers implements AuthenticationSuccessHandler, AuthenticationFailureHandler {

    @Resource
    IUserService userService;

    @Resource
    OidcProviderService oidcProviderService;

    @Resource
    AuthSessionService authSessionService;

    @Resource
    AuthProperties authProperties;

    @Resource
    AuditRecorder auditRecorder;

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        endFlowSession(request);
        if ( !(authentication instanceof OAuth2AuthenticationToken oauth) ) {
            redirectError(response, "unsupported_authentication");
            return;
        }
        String provider = oauth.getAuthorizedClientRegistrationId();
        OAuth2User oauthUser = oauth.getPrincipal();
        User user;
        try {
            if ( oauthUser instanceof OidcUser oidcUser ) {
                user = userService.resolveExternalUser(
                        provider,
                        oidcUser.getSubject(),
                        oidcUser.getEmail(),
                        Boolean.TRUE.equals(oidcUser.getEmailVerified()),
                        oidcUser.getPreferredUsername(),
                        oidcUser.getFullName()
                );
            } else {
                // Plain OAuth2 provider (e.g. GitHub): the user-info endpoint only exposes verified emails
                Object id = oauthUser.getAttribute("id");
                user = userService.resolveExternalUser(
                        provider,
                        id != null ? String.valueOf(id) : oauthUser.getName(),
                        oauthUser.getAttribute("email"),
                        true,
                        oauthUser.getAttribute("login"),
                        oauthUser.getAttribute("name")
                );
            }
            user = oidcProviderService.syncGroups(user, provider, oauthUser.getAttributes());
        } catch ( ParamValidateException e ) {
            log.warn("OIDC login rejected for provider {}: {}", provider, e.getMessage());
            auditOidcFailure(provider, e.getMessage());
            redirectError(response, e.getMessage());
            return;
        }
        AuthSessionService.IssuedTokens tokens = authSessionService.createSession(user, request, "oidc:" + provider);
        authSessionService.writeRefreshCookie(response, tokens.refreshToken());
        response.sendRedirect(UriComponentsBuilder.fromUriString(authProperties.getOauthSuccessRedirect())
                .queryParam("oauth", "success")
                .build().toUriString());
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        endFlowSession(request);
        log.warn("OIDC login failed: {}", exception.getMessage());
        auditOidcFailure(null, exception.getMessage());
        redirectError(response, exception.getMessage());
    }

    private void auditOidcFailure(String provider, String message) {
        auditRecorder.record(AuditEvent.of(AuditAction.LOGIN_FAILED)
                .failed(444, message)
                .actor(new AuditEvent.Actor(null, null, null, null))
                .detail("method", provider == null ? "oidc" : "oidc:" + provider));
    }

    private void redirectError(HttpServletResponse response, String message) throws IOException {
        response.sendRedirect(UriComponentsBuilder.fromUriString(authProperties.getOauthSuccessRedirect())
                .queryParam("oauth", "error")
                .queryParam("message", message == null ? "OIDC login failed" : message)
                .encode()
                .build().toUriString());
    }

    /**
     * The HTTP session is only used to hold the authorization request during the OIDC flow
     */
    private static void endFlowSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if ( session != null ) {
            session.invalidate();
        }
    }
}
