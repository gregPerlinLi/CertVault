package com.gregperlinli.certvault.config;

import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.AccessTokenService;
import com.gregperlinli.certvault.security.BearerTokenAuthenticationFilter;
import com.gregperlinli.certvault.security.CookieAuthorizationRequestRepository;
import com.gregperlinli.certvault.security.DefaultUserNameAttributes;
import com.gregperlinli.certvault.security.OAuth2LoginHandlers;
import com.gregperlinli.certvault.security.OidcProviderService;
import com.gregperlinli.certvault.service.interfaces.IApiTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.logout.LogoutFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.List;

/**
 * Web Security Configuration
 * <p>
 * Stateless: requests are authenticated with {@code Authorization: Bearer <token>}, where the token is
 * a JWT access token (web UI) or an API token (CLI / automation). The HTTP session is only used
 * transiently during the OIDC authorization code flow.
 *
 * @author gregPerlinLi
 * @version 3.0.0
 * @className {@code WebSecurityConfig}
 * @date 2025/3/3
 */
@EnableMethodSecurity
@EnableWebSecurity
@Configuration
@Slf4j
public class WebSecurityConfig {

    public static final String OAUTH_CALLBACK_BASE_URI = "/api/v1/auth/oauth/callback/*";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   JwtDecoder jwtDecoder,
                                                   AccessTokenService accessTokenService,
                                                   IApiTokenService apiTokenService,
                                                   OAuth2LoginHandlers oauth2LoginHandlers,
                                                   OidcProviderService oidcProviderService,
                                                   AuthProperties authProperties,
                                                   com.gregperlinli.certvault.config.properties.McpProperties mcpProperties,
                                                   com.gregperlinli.certvault.mcp.McpRateLimiter mcpRateLimiter,
                                                   com.gregperlinli.certvault.oauth.OAuthGrantService oauthGrantService,
                                                   com.gregperlinli.certvault.oauth.OAuthResources oauthResources,
                                                   byte[] cookieEncryptionKey) throws Exception {
        AuthenticationEntryPoint entryPoint = (request, response, e) -> writeUnauthorized(request, response, e,
                // MCP clients find the authorization server through the challenge
                com.gregperlinli.certvault.mcp.McpEndpointFilter.matches(request)
                        ? oauthResources.mcpChallenge("invalid_token") : "Bearer");
        AccessDeniedHandler accessDeniedHandler = WebSecurityConfig::writeForbidden;

        List<String> origins = authProperties.getCors().getAllowedOrigins();
        if ( origins == null || origins.isEmpty() ) {
            http.cors(AbstractHttpConfigurer::disable);
        } else {
            http.cors(cors -> cors.configurationSource(corsConfigurationSource(origins)));
        }

        BearerTokenAuthenticationFilter bearerFilter = new BearerTokenAuthenticationFilter(jwtDecoder,
                accessTokenService, apiTokenService, oauthGrantService, entryPoint, accessDeniedHandler);
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sess -> sess.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS).permitAll()
                        // Public CA certificates linked from issued certificates (Authority Information Access)
                        .requestMatchers(HttpMethod.GET, "/pki/**").permitAll()
                        .requestMatchers("/oauth2/**", "/api/v1/auth/oauth/callback/**")
                            .access((authentication, context) ->
                                    new org.springframework.security.authorization.AuthorizationDecision(oidcProviderService.available()))
                        // Managing credentials and sessions requires an interactive login, not an API token
                        .requestMatchers("/api/*/user/token/**", "/api/*/user/token",
                                "/api/*/superadmin/token/**", "/api/*/superadmin/token",
                                "/api/*/user/session/**", "/api/*/user/logout",
                                // One-time private key links are for the person, never for the token that made them
                                "/api/*/user/privkey-link/**",
                                // Requests of the CLI are answered by the person, never by the CLI
                                "/api/*/user/cli-request", "/api/*/user/cli-request/**",
                                "/api/*/user/message", "/api/*/user/message/**",
                                "/api/*/superadmin/announcement", "/api/*/superadmin/announcement/**",
                                "/api/*/user/passkey", "/api/*/user/passkey/**",
                                "/api/*/superadmin/group", "/api/*/superadmin/group/**",
                                "/api/*/superadmin/settings",
                                "/api/*/superadmin/oidc", "/api/*/superadmin/oidc/**",
                                // Applications cannot authorize applications
                                "/api/*/user/oauth/**", "/api/*/superadmin/oauth/**")
                            .hasAuthority(BearerTokenAuthenticationFilter.SESSION_AUTHORITY)
                        .requestMatchers(HttpMethod.PATCH, "/api/*/user/profile")
                            .hasAuthority(BearerTokenAuthenticationFilter.SESSION_AUTHORITY)
                        .requestMatchers("/api/*/superadmin/**").hasRole("SUPERADMIN")
                        .requestMatchers("/api/*/admin/**").hasAnyRole("ADMIN", "SUPERADMIN")
                        .requestMatchers("/api/*/user/**").hasAnyRole("USER", "ADMIN", "SUPERADMIN")
                        .anyRequest().permitAll()
                )
                .oauth2Login(oauth2 -> oauth2
                        .loginPage("/")
                        // Keep the login state in an encrypted cookie, not the HTTP session, so any replica
                        // can complete the flow
                        .authorizationEndpoint(endpoint -> endpoint.authorizationRequestRepository(
                                new CookieAuthorizationRequestRepository(cookieEncryptionKey,
                                        authProperties.getRefreshToken().isCookieSecure())))
                        .redirectionEndpoint(endpoint -> endpoint.baseUri(OAUTH_CALLBACK_BASE_URI))
                        .userInfoEndpoint(userInfo -> userInfo
                                .oidcUserService(DefaultUserNameAttributes.oidcUserService())
                                .userService(DefaultUserNameAttributes.oauth2UserService()))
                        .successHandler(oauth2LoginHandlers)
                        .failureHandler(oauth2LoginHandlers)
                )
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .defaultAuthenticationEntryPointFor(entryPoint, request -> true)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .addFilterBefore(bearerFilter, LogoutFilter.class)
                // Only API tokens with the mcp permission reach the MCP endpoint
                .addFilterAfter(new com.gregperlinli.certvault.mcp.McpEndpointFilter(mcpProperties, mcpRateLimiter, oauthResources),
                        BearerTokenAuthenticationFilter.class)
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .anonymous(anonymous -> {});

        return http.build();
    }

    private static UrlBasedCorsConfigurationSource corsConfigurationSource(List<String> origins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    private static void writeUnauthorized(HttpServletRequest request, HttpServletResponse response,
                                          org.springframework.security.core.AuthenticationException e,
                                          String challenge) throws IOException {
        log.debug("Unauthenticated request {} {}: {}", request.getMethod(), request.getRequestURI(), e.getMessage());
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, challenge);
        String msg = e instanceof org.springframework.security.authentication.BadCredentialsException
                ? e.getMessage() : "Authentication required.";
        write(response, HttpServletResponse.SC_UNAUTHORIZED, ResultStatusCodeConstant.UNAUTHORIZED.getResultCode(), msg);
    }

    private static void writeForbidden(HttpServletRequest request, HttpServletResponse response,
                                       org.springframework.security.access.AccessDeniedException e) throws IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        log.warn("User [{}] denied access to {} {}: {}",
                authentication != null ? authentication.getName() : "anonymous",
                request.getMethod(), request.getRequestURI(), e.getMessage());
        // API token scope and permission denials name what is missing, so the token can be fixed
        // (raised by BearerTokenAuthenticationFilter before the security context is set)
        boolean token = e.getMessage() != null && (e.getMessage().startsWith("The API token")
                || e.getMessage().startsWith("The application ") || e.getMessage().startsWith("This API is not available"));
        write(response, HttpServletResponse.SC_FORBIDDEN, ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                token ? e.getMessage() : "Insufficient privileges.");
    }

    private static void write(HttpServletResponse response, int status, int code, String msg) throws IOException {
        if ( response.isCommitted() ) {
            return;
        }
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(MAPPER.writeValueAsString(new ResultVO<Void>(code, msg)));
    }
}
