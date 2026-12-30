package com.gregperlinli.certvault.oauth;

import com.gregperlinli.certvault.config.properties.OAuthServerProperties;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.support.NoOpCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.*;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationConverter;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Endpoints of the OAuth 2.1 authorization server, built on Spring Security's. Differences to its defaults:
 * <ul>
 * <li>there is no server-side login: a validated request is stored and the browser sent to the consent page of the
 * web UI, which answers it through the REST API with the user's session;</li>
 * <li>tokens are opaque, stored as hashes and bound to one resource (RFC 8707);</li>
 * <li>public clients get rotating refresh tokens and can revoke them;</li>
 * <li>authorization responses name the issuer (RFC 9207).</li>
 * </ul>
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Configuration
@ConditionalOnProperty(prefix = "oauth-server", name = "enabled", havingValue = "true")
public class OAuthServerConfig {

    static final String AUTHORIZE = "/oauth/authorize";
    static final String TOKEN = "/oauth/token";
    static final String REVOKE = "/oauth/revoke";
    static final String DEVICE = "/oauth/device_authorization";
    static final String REGISTER = "/oauth/register";
    /** Page of the web UI */
    static final String CONSENT_PAGE = "/oauth/consent";

    private static final String PUBLIC_CLIENT = "certvault.public-client";

    @Bean
    @Order(1)
    SecurityFilterChain oauthServerFilterChain(HttpSecurity http, OAuthClients clients, OAuthGrantStore store,
                                               OAuthGrantService grants, OAuthResources resources,
                                               OAuthServerProperties properties) throws Exception {
        String issuer = resources.issuer();
        OAuth2AuthorizationServerConfigurer server = new OAuth2AuthorizationServerConfigurer();
        http.securityMatcher(server.getEndpointsMatcher())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(c -> c.disable())
                .with(server, as -> as
                        .registeredClientRepository(clients)
                        .authorizationService(store)
                        .authorizationServerSettings(AuthorizationServerSettings.builder().issuer(issuer)
                                .authorizationEndpoint(AUTHORIZE).tokenEndpoint(TOKEN).tokenRevocationEndpoint(REVOKE)
                                .deviceAuthorizationEndpoint(DEVICE)
                                // Not offered; they get paths of their own so they do not shadow anything
                                .deviceVerificationEndpoint("/oauth/unused/device").jwkSetEndpoint("/oauth/unused/jwks")
                                .tokenIntrospectionEndpoint("/oauth/unused/introspect").build())
                        .tokenGenerator(tokenGenerator(resources))
                        .clientAuthentication(c -> c.authenticationConverter(publicClientConverter())
                                .authenticationProvider(publicClientProvider(clients)))
                        .authorizationEndpoint(a -> a
                                .authorizationCodeRequestAuthenticationValidator(OAuthServerConfig::validate)
                                // Instead of the default ones, which expect a signed in user here
                                .authenticationProviders(p -> {
                                    p.clear();
                                    p.add(authorizeProvider(clients, grants, resources));
                                })
                                .errorResponseHandler((req, res, e) -> authorizeError(grants, issuer, res, e))
                                .consentPage(issuer + CONSENT_PAGE))
                        .tokenEndpoint(t -> t.authenticationProviders(p -> p.forEach(OAuthServerConfig::singleUseByStore))
                                .accessTokenRequestConverters(converters ->
                                converters.replaceAll(OAuthServerConfig::keepGrantedScopes)))
                        .deviceAuthorizationEndpoint(d -> d.verificationUri(issuer + "/device"))
                        .authorizationServerMetadataEndpoint(m -> m.authorizationServerMetadataCustomizer(b ->
                                b.claims(claims -> metadata(claims, issuer, properties)))))
                .authorizeHttpRequests(a -> a.requestMatchers(AUTHORIZE).permitAll().anyRequest().authenticated());
        return http.build();
    }

    private static void metadata(Map<String, Object> claims, String issuer, OAuthServerProperties properties) {
        claims.keySet().removeAll(Set.of("jwks_uri", "introspection_endpoint",
                "introspection_endpoint_auth_methods_supported", "tls_client_certificate_bound_access_tokens",
                "dpop_signing_alg_values_supported"));
        claims.put("grant_types_supported", List.of("authorization_code", "refresh_token",
                AuthorizationGrantType.DEVICE_CODE.getValue()));
        claims.put("token_endpoint_auth_methods_supported", List.of("none"));
        claims.put("revocation_endpoint_auth_methods_supported", List.of("none"));
        claims.put("scopes_supported", List.copyOf(OAuthResources.scopes(true)));
        claims.put("authorization_response_iss_parameter_supported", true);
        claims.put("client_id_metadata_document_supported", properties.getCimd().isEnabled());
        if ( properties.getDcr().isEnabled() ) {
            claims.put("registration_endpoint", issuer + REGISTER);
        }
    }

    // ---- authorization endpoint ----

    private static void validate(OAuth2AuthorizationCodeRequestAuthenticationContext context) {
        OAuth2AuthorizationCodeRequestAuthenticationToken request = context.getAuthentication();
        RegisteredClient client = context.getRegisteredClient();
        String redirect = redirectUri(client, request.getRedirectUri());
        if ( redirect == null || !RedirectUris.matches(client.getRedirectUris(), redirect) ) {
            // Never redirect to an address that is not registered
            throw failure("invalid_redirect_uri", "The redirect URI is not registered for this application.", request, null);
        }
        if ( request.getState() != null && request.getState().length() > 2000 ) {
            throw failure(OAuth2ErrorCodes.INVALID_REQUEST, "The state is too long.", request, redirect);
        }
        if ( !request.getScopes().isEmpty() && request.getScopes().stream().noneMatch(client.getScopes()::contains) ) {
            throw failure(OAuth2ErrorCodes.INVALID_SCOPE, "None of the scopes is available to this client.", request, redirect);
        }
    }

    private static String redirectUri(RegisteredClient client, String requested) {
        return requested != null && !requested.isBlank() ? requested
                : client.getRedirectUris().size() == 1 ? client.getRedirectUris().iterator().next() : null;
    }

    /** Stores the request and sends the browser to the consent page; nobody is signed in on this endpoint */
    private static AuthenticationProvider authorizeProvider(OAuthClients clients, OAuthGrantService grants,
                                                            OAuthResources resources) {
        return new AuthenticationProvider() {
            @Override
            public Authentication authenticate(Authentication authentication) {
                var request = (OAuth2AuthorizationCodeRequestAuthenticationToken) authentication;
                RegisteredClient client = clients.findByClientId(request.getClientId());
                if ( !request.isValidated() || client == null ) {
                    throw failure(OAuth2ErrorCodes.INVALID_REQUEST, "The request is not valid.", request, null);
                }
                String redirect = redirectUri(client, request.getRedirectUri());
                String resource = resources.resolve(client.getClientId(), request.getAdditionalParameters().get("resource"));
                if ( resource == null ) {
                    throw failure("invalid_target", "The requested resource is not available to this client.", request, redirect);
                }
                // Unknown scopes are ignored; the token response names what was granted
                List<String> scopes = client.getScopes().stream()
                        .filter(s -> request.getScopes().isEmpty() || request.getScopes().contains(s)).toList();
                String ticket = grants.start(client, resource, scopes, redirect, request.getState(),
                        (String) request.getAdditionalParameters().get("code_challenge"),
                        RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a.getRequest() : null);
                return new OAuth2AuthorizationConsentAuthenticationToken(request.getAuthorizationUri(), client.getClientId(),
                        (Authentication) request.getPrincipal(), ticket, null, null);
            }

            @Override
            public boolean supports(Class<?> type) {
                return OAuth2AuthorizationCodeRequestAuthenticationToken.class.isAssignableFrom(type);
            }
        };
    }

    private static OAuth2AuthorizationCodeRequestAuthenticationException failure(String code, String message,
            OAuth2AuthorizationCodeRequestAuthenticationToken r, String redirect) {
        return new OAuth2AuthorizationCodeRequestAuthenticationException(new OAuth2Error(code, message, null),
                new OAuth2AuthorizationCodeRequestAuthenticationToken(r.getAuthorizationUri(), r.getClientId(),
                        (Authentication) r.getPrincipal(), redirect, r.getState(), r.getScopes(), r.getAdditionalParameters()));
    }

    private static void authorizeError(OAuthGrantService grants, String issuer, HttpServletResponse response,
                                       AuthenticationException e) throws IOException {
        OAuth2Error error = e instanceof OAuth2AuthenticationException o ? o.getError() : new OAuth2Error(OAuth2ErrorCodes.SERVER_ERROR);
        var request = e instanceof OAuth2AuthorizationCodeRequestAuthenticationException c
                ? c.getAuthorizationCodeRequestAuthentication() : null;
        if ( request != null && request.getRedirectUri() != null && !request.getRedirectUri().isBlank() ) {
            Map<String, String> params = new LinkedHashMap<>();
            params.put("error", error.getErrorCode());
            if ( error.getDescription() != null ) {
                params.put("error_description", error.getDescription());
            }
            response.sendRedirect(grants.respond(request.getRedirectUri(), request.getState(), params));
            return;
        }
        // The client or its address is not trustworthy: tell the user instead
        String reason = error.getDescription() != null && error.getDescription().endsWith("client_id") ? "invalid_client"
                : error.getErrorCode();
        response.sendRedirect(issuer + CONSENT_PAGE + "?error=" + URLEncoder.encode(reason, StandardCharsets.UTF_8));
    }

    // ---- token endpoint ----

    /**
     * The version column of {@link OAuthGrantStore} makes sure that codes and refresh tokens are exchanged once, on all
     * replicas. The framework's own registry only knows one replica, and ends the authorization when a client sends the
     * same refresh token twice at once, so it is replaced by one that remembers nothing.
     */
    private static void singleUseByStore(AuthenticationProvider provider) {
        OAuth2TokenSingleUseRegistry none = new OAuth2TokenSingleUseRegistry(new NoOpCache("oauth-single-use"));
        switch ( provider ) {
            case OAuth2AuthorizationCodeAuthenticationProvider p -> p.setTokenSingleUseRegistry(none);
            case OAuth2RefreshTokenAuthenticationProvider p -> p.setTokenSingleUseRegistry(none);
            case OAuth2DeviceCodeAuthenticationProvider p -> p.setTokenSingleUseRegistry(none);
            default -> {
            }
        }
    }

    private static OAuth2TokenGenerator<OAuth2Token> tokenGenerator(OAuthResources resources) {
        return context -> {
            String bound = context.getAuthorization() == null ? null : context.getAuthorization().getAttribute(OAuthGrantStore.RESOURCE);
            Object asked = context.getAuthorizationGrant() instanceof OAuth2AuthorizationGrantAuthenticationToken g
                    ? g.getAdditionalParameters().get("resource") : null;
            // The stored binding counts; a different resource in the token request is refused
            if ( bound == null || !bound.equals(resources.resolve(context.getRegisteredClient().getClientId(), asked)) ) {
                throw OAuthGrantStore.invalidTarget();
            }
            Instant now = Instant.now();
            var settings = context.getRegisteredClient().getTokenSettings();
            if ( OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType()) ) {
                return new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, OAuthGrantService.ACCESS_PREFIX
                        + AuthUtils.randomToken(32), now, now.plus(settings.getAccessTokenTimeToLive()), context.getAuthorizedScopes());
            }
            return OAuth2TokenType.REFRESH_TOKEN.equals(context.getTokenType()) ? new OAuth2RefreshToken("cvr_"
                    + AuthUtils.randomToken(32), now, now.plus(settings.getRefreshTokenTimeToLive())) : null;
        };
    }

    /**
     * Refreshing always yields the scopes the user agreed to. Clients that repeat the scopes they first asked for,
     * more than were granted, would otherwise fail after the first hour.
     */
    private static AuthenticationConverter keepGrantedScopes(AuthenticationConverter converter) {
        return request -> {
            Authentication converted = converter.convert(request);
            return converted instanceof OAuth2RefreshTokenAuthenticationToken t
                    ? new OAuth2RefreshTokenAuthenticationToken(t.getRefreshToken(), (Authentication) t.getPrincipal(), null,
                    t.getAdditionalParameters()) : converted;
        };
    }

    /** Clients without a secret identify themselves by client_id; with a code, PKCE authenticates them as well */
    private static AuthenticationConverter publicClientConverter() {
        return request -> {
            String grant = request.getParameter("grant_type");
            String path = path(request);
            boolean applies = path.equals(REVOKE) || path.equals(DEVICE) || (path.equals(TOKEN)
                    && ("refresh_token".equals(grant) || AuthorizationGrantType.DEVICE_CODE.getValue().equals(grant)));
            String[] ids = request.getParameterValues("client_id");
            if ( !applies || ids == null || ids.length != 1 || ids[0].isBlank() ) {
                return null;
            }
            return new OAuth2ClientAuthenticationToken(ids[0], ClientAuthenticationMethod.NONE, null, Map.of(PUBLIC_CLIENT, true));
        };
    }

    private static AuthenticationProvider publicClientProvider(OAuthClients clients) {
        return new AuthenticationProvider() {
            @Override
            public Authentication authenticate(Authentication authentication) {
                var token = (OAuth2ClientAuthenticationToken) authentication;
                if ( !token.getAdditionalParameters().containsKey(PUBLIC_CLIENT) ) {
                    return null;
                }
                RegisteredClient client = clients.findByClientId(token.getPrincipal().toString());
                if ( client == null ) {
                    throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_CLIENT);
                }
                return new OAuth2ClientAuthenticationToken(client, ClientAuthenticationMethod.NONE, null);
            }

            @Override
            public boolean supports(Class<?> type) {
                return OAuth2ClientAuthenticationToken.class.isAssignableFrom(type);
            }
        };
    }

    private static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
