package com.gregperlinli.certvault.mcp;

import com.gregperlinli.certvault.config.properties.McpProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.TokenPermission;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

/**
 * Guards the MCP endpoint, after the bearer token filter: only API tokens with the mcp permission and OAuth access
 * tokens issued for it get through,
 * requests from browser pages are refused, and each token is rate limited.
 * <p>
 * What a tool may do is checked per tool, against the token's other permissions.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Slf4j
public class McpEndpointFilter extends OncePerRequestFilter {

    public static final String PATH = "/mcp";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final McpProperties properties;

    private final McpRateLimiter rateLimiter;

    private final com.gregperlinli.certvault.oauth.OAuthResources oauthResources;

    public McpEndpointFilter(McpProperties properties, McpRateLimiter rateLimiter,
                             com.gregperlinli.certvault.oauth.OAuthResources oauthResources) {
        this.properties = properties;
        this.oauthResources = oauthResources;
        this.rateLimiter = rateLimiter;
    }

    /**
     * @return whether a request is for the MCP endpoint
     */
    public static boolean matches(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.equals(PATH) || path.equals(PATH + "/");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if ( !properties.isEnabled() ) {
            write(response, HttpServletResponse.SC_NOT_FOUND, ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(),
                    "The MCP endpoint is not enabled on this server.");
            return;
        }
        // Browser pages must not drive the endpoint with a user's token (DNS rebinding, stolen tokens)
        if ( request.getHeader(HttpHeaders.ORIGIN) != null ) {
            write(response, HttpServletResponse.SC_FORBIDDEN, ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                    "Requests from web pages are not accepted by the MCP endpoint.");
            return;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        CertVaultPrincipal principal = authentication != null
                && authentication.getPrincipal() instanceof CertVaultPrincipal p ? p : null;
        if ( principal == null ) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, oauthResources.mcpChallenge(null));
            write(response, HttpServletResponse.SC_UNAUTHORIZED, ResultStatusCodeConstant.UNAUTHORIZED.getResultCode(),
                    oauthResources.mcpAvailable() ? "Sign in with OAuth, or send an API token with the mcp permission."
                            : "An API token with the mcp permission is required: Authorization: Bearer cvt_...");
            return;
        }
        if ( principal.credentialId() == null ) {
            write(response, HttpServletResponse.SC_FORBIDDEN, ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                    "The MCP endpoint does not accept sign-in sessions.");
            return;
        }
        // OAuth tokens that get here were issued for this endpoint
        if ( principal.oauth() == null && !principal.allows(TokenPermission.MCP) ) {
            write(response, HttpServletResponse.SC_FORBIDDEN, ResultStatusCodeConstant.FORBIDDEN.getResultCode(),
                    "The API token does not have the mcp permission, which must be granted explicitly.");
            return;
        }
        long wait = rateLimiter.request(principal.credentialId());
        if ( wait > 0 ) {
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(wait));
            write(response, 429, 429, "Too many MCP requests for this token; try again in " + wait + " seconds.");
            return;
        }
        McpCall.mark(request, request.getHeader(HttpHeaders.USER_AGENT));
        chain.doFilter(request, response);
    }

    private static void write(HttpServletResponse response, int status, int code, String msg) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(MAPPER.writeValueAsString(new ResultVO<Void>(code, msg)));
    }
}
