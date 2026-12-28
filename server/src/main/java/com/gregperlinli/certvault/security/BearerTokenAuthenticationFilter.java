package com.gregperlinli.certvault.security;

import com.gregperlinli.certvault.service.impl.ApiTokenServiceImpl;
import com.gregperlinli.certvault.service.interfaces.IApiTokenService;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Authenticate requests carrying {@code Authorization: Bearer <token>}, where the token is
 * either a JWT access token or an API token ({@code cvt_...}).
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Slf4j
public class BearerTokenAuthenticationFilter extends OncePerRequestFilter {

    /**
     * Granted to principals authenticated by an interactive login (access token)
     */
    public static final String SESSION_AUTHORITY = "AUTH_SESSION";

    private static final String BEARER = "bearer ";

    private final JwtDecoder jwtDecoder;

    private final AccessTokenService accessTokenService;

    private final IApiTokenService apiTokenService;

    private final com.gregperlinli.certvault.oauth.OAuthGrantService oauthGrantService;

    private final AuthenticationEntryPoint entryPoint;

    private final AccessDeniedHandler accessDeniedHandler;

    public BearerTokenAuthenticationFilter(JwtDecoder jwtDecoder,
                                           AccessTokenService accessTokenService,
                                           IApiTokenService apiTokenService,
                                           com.gregperlinli.certvault.oauth.OAuthGrantService oauthGrantService,
                                           AuthenticationEntryPoint entryPoint,
                                           AccessDeniedHandler accessDeniedHandler) {
        this.jwtDecoder = jwtDecoder;
        this.accessTokenService = accessTokenService;
        this.apiTokenService = apiTokenService;
        this.oauthGrantService = oauthGrantService;
        this.entryPoint = entryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if ( header == null || header.length() <= BEARER.length()
                || !header.regionMatches(true, 0, BEARER, 0, BEARER.length()) ) {
            chain.doFilter(request, response);
            return;
        }
        String token = header.substring(BEARER.length()).trim();

        CertVaultAuthenticationToken authentication;
        if ( token.startsWith(ApiTokenServiceImpl.TOKEN_PREFIX) ) {
            authentication = apiTokenService.authenticate(token);
            if ( authentication == null ) {
                entryPoint.commence(request, response, new BadCredentialsException("Invalid or expired API token."));
                return;
            }
            String method = request.getMethod();
            boolean safe = "GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)
                    // MCP is POST only; each tool checks the permission it needs (McpEndpointFilter)
                    || com.gregperlinli.certvault.mcp.McpEndpointFilter.matches(request);
            if ( !safe && !authentication.getPrincipal().scopes().contains(TokenScope.WRITE.getValue()) ) {
                accessDeniedHandler.handle(request, response, new AccessDeniedException("The API token does not have the write scope."));
                return;
            }
            CertVaultPrincipal principal = authentication.getPrincipal();
            String denied = TokenPermission.deny(principal.scopes(), principal.permissions(), method,
                    request.getRequestURI().substring(request.getContextPath().length()));
            if ( denied != null ) {
                accessDeniedHandler.handle(request, response, new AccessDeniedException(denied));
                return;
            }
        } else if ( token.startsWith(com.gregperlinli.certvault.oauth.OAuthGrantService.ACCESS_PREFIX) ) {
            boolean mcp = com.gregperlinli.certvault.mcp.McpEndpointFilter.matches(request);
            authentication = oauthGrantService.authenticate(token, mcp);
            if ( authentication == null ) {
                entryPoint.commence(request, response, new BadCredentialsException("Invalid or expired access token."));
                return;
            }
            String denied = mcp ? null : TokenPermission.denyOAuth(authentication.getPrincipal().permissions(),
                    request.getMethod(), request.getRequestURI().substring(request.getContextPath().length()));
            if ( denied != null ) {
                accessDeniedHandler.handle(request, response, new AccessDeniedException(denied));
                return;
            }
        } else {
            try {
                Jwt jwt = jwtDecoder.decode(token);
                CertVaultPrincipal principal = accessTokenService.toPrincipal(jwt);
                if ( principal.uid() == null || accessTokenService.isSessionRevoked(principal.sessionId()) ) {
                    entryPoint.commence(request, response, new BadCredentialsException("The session has ended."));
                    return;
                }
                List<GrantedAuthority> authorities = new ArrayList<>();
                authorities.add(new SimpleGrantedAuthority("ROLE_" + AuthUtils.roleIdToRoleName(principal.role())));
                authorities.add(new SimpleGrantedAuthority(SESSION_AUTHORITY));
                principal.scopes().forEach(s -> authorities.add(new SimpleGrantedAuthority("SCOPE_" + s)));
                authentication = new CertVaultAuthenticationToken(principal, authorities);
            } catch ( JwtException e ) {
                log.debug("Invalid access token: {}", e.getMessage());
                entryPoint.commence(request, response, new BadCredentialsException("Invalid or expired access token."));
                return;
            }
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
