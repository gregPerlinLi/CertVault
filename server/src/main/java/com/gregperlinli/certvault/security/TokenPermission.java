package com.gregperlinli.certvault.security;

import com.gregperlinli.certvault.constant.AccountTypeConstant;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Fine-grained API token permissions, each under one {@link TokenScope}.
 * <p>
 * A token without any permission behaves as before: its scopes alone decide. Once a token has permissions, every
 * API request must match one it is granted: one selected explicitly, or any permission of a scope that is
 * selected without narrowing it down. {@link #explicit()} permissions (private key exports) are never implied,
 * not even for tokens without permissions.
 *
 * @author gregPerlinLi
 * @since 2026-12-19
 */
public enum TokenPermission {

    // ---- read ----
    PROFILE_READ("profile:read", TokenScope.READ, AccountTypeConstant.USER, false,
            route("GET", "/api/*/user/profile"), route("GET", "/api/*/user/mcp"),
            route("GET", "/api/*/user/about")),
    SSL_READ("ssl:read", TokenScope.READ, AccountTypeConstant.USER, false,
            route("GET", "/api/*/user/cert/ssl"), route("GET", "/api/*/user/cert/ssl/count"),
            route("GET", "/api/*/user/cert/ssl/*/cer"), route("GET", "/api/*/user/cert/ssl/*/chains")),
    CA_READ("ca:read", TokenScope.READ, AccountTypeConstant.USER, false,
            route("GET", "/api/*/user/cert/ca"), route("GET", "/api/*/user/cert/ca/count"),
            route("GET", "/api/*/user/cert/ca/*/cer"), route("GET", "/api/*/user/cert/ca/*/chains")),
    AUDIT_READ("audit:read", TokenScope.READ, AccountTypeConstant.USER, false,
            route("GET", "/api/*/user/audit")),
    /** Connect to the MCP endpoint (/mcp); what the tools may do still depends on the other permissions */
    MCP("mcp", TokenScope.READ, AccountTypeConstant.USER, true),

    // ---- write ----
    SSL_ISSUE("ssl:issue", TokenScope.WRITE, AccountTypeConstant.USER, false,
            route("POST", "/api/*/user/cert/ssl")),
    SSL_RENEW("ssl:renew", TokenScope.WRITE, AccountTypeConstant.USER, false,
            route("PUT", "/api/*/user/cert/ssl/*")),
    SSL_COMMENT("ssl:comment", TokenScope.WRITE, AccountTypeConstant.USER, false,
            route("PATCH", "/api/*/user/cert/ssl/*/comment")),
    SSL_REVOKE("ssl:revoke", TokenScope.WRITE, AccountTypeConstant.USER, false,
            route("POST", "/api/*/user/cert/ssl/*/revoke")),
    SSL_DELETE("ssl:delete", TokenScope.WRITE, AccountTypeConstant.USER, false,
            route("DELETE", "/api/*/user/cert/ssl/*")),
    SSL_PRIVKEY("ssl:privkey", TokenScope.WRITE, AccountTypeConstant.USER, true,
            route("POST", "/api/*/user/cert/ssl/*/privkey"), route("POST", "/api/*/user/cert/ssl/*/mobileconfig"),
            // The CLI asks, the user approves in the web UI
            route("POST", "/api/*/user/cli/privkey-request"), route("GET", "/api/*/user/cli/privkey-request/*"),
            route("POST", "/api/*/user/cli/privkey-request/*/collect"),
            route("DELETE", "/api/*/user/cli/privkey-request/*")),
    /** Without a password: only for API tokens, only for the owner's own certificates, see ApiTokenServiceImpl */
    SSL_PRIVKEY_UNATTENDED("ssl:privkey:unattended", TokenScope.WRITE, AccountTypeConstant.USER, true,
            route("POST", "/api/*/user/cert/ssl/*/privkey/unattended")),
    TOOLS("tools", TokenScope.WRITE, AccountTypeConstant.USER, false,
            route("POST", "/api/*/user/cert/analyze"), route("POST", "/api/*/user/cert/inspect"),
            route("POST", "/api/*/user/cert/chain/analyze"), route("POST", "/api/*/user/cert/privkey/analyze"),
            route("POST", "/api/*/user/cert/convert/**")),

    // ---- admin ----
    CA_VIEW("ca:view", TokenScope.ADMIN, AccountTypeConstant.ADMIN, false,
            route("GET", "/api/*/admin/cert/ca"), route("GET", "/api/*/admin/cert/ca/count"),
            route("GET", "/api/*/admin/cert/ca/*/count"), route("GET", "/api/*/admin/cert/ca/*/cer"),
            route("GET", "/api/*/admin/cert/ca/*/certificates"),
            route("GET", "/api/*/superadmin/cert/ca/count"), route("GET", "/api/*/superadmin/cert/ssl/count")),
    CA_MANAGE("ca:manage", TokenScope.ADMIN, AccountTypeConstant.ADMIN, false,
            route("POST", "/api/*/admin/cert/ca"), route("POST", "/api/*/admin/cert/ca/import"),
            route("PUT", "/api/*/admin/cert/ca/*"), route("PATCH", "/api/*/admin/cert/ca/*/comment"),
            route("PATCH", "/api/*/admin/cert/ca/*/available")),
    CA_REVOKE("ca:revoke", TokenScope.ADMIN, AccountTypeConstant.ADMIN, false,
            route("POST", "/api/*/admin/cert/ca/*/revoke"), route("DELETE", "/api/*/admin/cert/ca/*")),
    CA_PRIVKEY("ca:privkey", TokenScope.ADMIN, AccountTypeConstant.ADMIN, true,
            route("POST", "/api/*/admin/cert/ca/*/privkey")),
    /** Cross-signing affects every device trusting the issuer, so it is never implied */
    CA_CROSS("ca:cross", TokenScope.ADMIN, AccountTypeConstant.ADMIN, true,
            route("GET", "/api/*/admin/cert/cross/**"), route("POST", "/api/*/admin/cert/cross/**"),
            route("DELETE", "/api/*/admin/cert/cross/**"), route("PATCH", "/api/*/admin/cert/ca/*/certificates/*"),
            route("POST", "/api/*/admin/cert/ca/*/certificates/*/revoke")),
    BINDING("binding", TokenScope.ADMIN, AccountTypeConstant.ADMIN, false,
            route("GET", "/api/*/admin/users"), route("GET", "/api/*/admin/users/count"),
            route("GET", "/api/*/admin/cert/ca/*/bind"), route("GET", "/api/*/admin/cert/ca/*/bind/not"),
            route("POST", "/api/*/admin/cert/ca/bind/create"), route("POST", "/api/*/admin/cert/ca/binds/create"),
            route("POST", "/api/*/admin/cert/ca/bind/delete"), route("POST", "/api/*/admin/cert/ca/binds/delete")),
    USERS_MANAGE("users:manage", TokenScope.ADMIN, AccountTypeConstant.SUPERADMIN, false,
            route("POST", "/api/*/superadmin/user"), route("POST", "/api/*/superadmin/users/create"),
            route("PATCH", "/api/*/superadmin/user/*"), route("PATCH", "/api/*/superadmin/users/role"),
            route("DELETE", "/api/*/superadmin/user/*"), route("POST", "/api/*/superadmin/users/delete")),
    SESSIONS_MANAGE("sessions:manage", TokenScope.ADMIN, AccountTypeConstant.SUPERADMIN, false,
            route("GET", "/api/*/superadmin/user/session"), route("GET", "/api/*/superadmin/user/session/*"),
            route("DELETE", "/api/*/superadmin/user/*/logout"), route("DELETE", "/api/*/superadmin/session/*/logout")),
    AUDIT_ALL("audit:all", TokenScope.ADMIN, AccountTypeConstant.SUPERADMIN, false,
            route("GET", "/api/*/superadmin/audit"), route("GET", "/api/*/superadmin/audit/export"));

    /** API paths whose access depends on token permissions */
    private static final PathPattern GUARDED = PathPatternParser.defaultInstance.parse("/api/*/{area:user|admin|superadmin}/**");

    private final String value;
    private final TokenScope scope;
    private final AccountTypeConstant minRole;
    private final boolean explicit;
    private final List<Route> routes;

    TokenPermission(String value, TokenScope scope, AccountTypeConstant minRole, boolean explicit, Route... routes) {
        this.value = value;
        this.scope = scope;
        this.minRole = minRole;
        this.explicit = explicit;
        this.routes = List.of(routes);
    }

    public String getValue() {
        return value;
    }

    /** The first-level scope this permission belongs to */
    public TokenScope scope() {
        return scope;
    }

    /** Lowest account role that may grant it */
    public AccountTypeConstant minRole() {
        return minRole;
    }

    /** Granted only when selected explicitly (private key exports) */
    public boolean explicit() {
        return explicit;
    }

    public List<Route> routes() {
        return routes;
    }

    public static TokenPermission of(String value) {
        return Arrays.stream(values()).filter(p -> p.value.equals(value)).findFirst().orElse(null);
    }

    public static boolean isValid(String value) {
        return of(value) != null;
    }

    /** Known permissions of a comma separated list, in declaration order */
    public static Set<String> parse(String joined) {
        if ( joined == null || joined.isBlank() ) {
            return new LinkedHashSet<>();
        }
        Set<String> given = Arrays.stream(joined.split(",")).map(String::trim).collect(Collectors.toSet());
        return Arrays.stream(values()).map(TokenPermission::getValue).filter(given::contains)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** Comma separated, in declaration order, for storage */
    public static String join(Set<String> values) {
        return Arrays.stream(values()).map(TokenPermission::getValue).filter(values::contains)
                .collect(Collectors.joining(","));
    }

    /**
     * The permission covering a request, or null when no permission does
     */
    public static TokenPermission match(String method, String path) {
        PathContainer container = PathContainer.parsePath(path);
        for (TokenPermission p : values()) {
            for (Route r : p.routes) {
                if ( r.method().equals(method) && r.pattern().matches(container) ) {
                    return p;
                }
            }
        }
        return null;
    }

    /**
     * Whether the permissions narrow the token down; explicit permissions (private keys) only add to it
     */
    public static boolean fineGrained(Set<String> permissions) {
        return permissions.stream().map(TokenPermission::of).anyMatch(q -> q != null && !q.explicit);
    }

    /**
     * Whether an API token may make a request. The write scope is checked separately and still applies to every
     * modifying request.
     *
     * @param scopes      first-level scopes of the token
     * @param permissions second-level permissions of the token
     * @return null when allowed, else the reason
     */
    public static String deny(Set<String> scopes, Set<String> permissions, String method, String path) {
        if ( "OPTIONS".equals(method) || !GUARDED.matches(PathContainer.parsePath(path)) ) {
            return null;
        }
        TokenPermission p = match("HEAD".equals(method) ? "GET" : method, path);
        if ( p != null && p.explicit ) {
            return permissions.contains(p.value) && scopes.contains(p.scope.getValue()) ? null
                    : "The API token does not have the " + p.value + " permission, which must be granted explicitly.";
        }
        if ( !fineGrained(permissions) ) {
            // Scopes only, as before
            return null;
        }
        if ( p == null ) {
            return "The API token has fine-grained permissions, and this API is not covered by any of them.";
        }
        if ( !scopes.contains(p.scope.getValue()) ) {
            return "The API token does not have the " + p.scope.getValue() + " scope.";
        }
        if ( permissions.contains(p.value) ) {
            return null;
        }
        // A scope selected without any of its permissions keeps all of them
        boolean narrowed = permissions.stream().map(TokenPermission::of)
                .anyMatch(q -> q != null && !q.explicit && q.scope == p.scope);
        return narrowed ? "The API token does not have the " + p.value + " permission." : null;
    }

    /**
     * Whether a token may use a permission, outside of any route (MCP tools): the same rules as {@link #deny}
     *
     * @param scopes      first-level scopes of the token
     * @param permissions second-level permissions of the token
     * @param p           permission needed
     * @return true when granted
     */
    public static boolean allows(Set<String> scopes, Set<String> permissions, TokenPermission p) {
        if ( !scopes.contains(p.scope.getValue()) ) {
            return false;
        }
        if ( p.explicit || permissions.contains(p.value) ) {
            return permissions.contains(p.value);
        }
        // A scope selected without any of its permissions keeps all of them
        return permissions.stream().map(TokenPermission::of)
                .noneMatch(q -> q != null && !q.explicit && q.scope == p.scope);
    }

    /**
     * Whether an OAuth application may make a request: only what the user agreed to, nothing is implied
     *
     * @param permissions granted permissions
     * @return null when allowed, else the reason
     */
    public static String denyOAuth(Set<String> permissions, String method, String path) {
        if ( "OPTIONS".equals(method) || !GUARDED.matches(PathContainer.parsePath(path)) ) {
            return null;
        }
        TokenPermission p = match("HEAD".equals(method) ? "GET" : method, path);
        if ( p == null ) {
            return "This API is not available to OAuth applications.";
        }
        return permissions.contains(p.value) ? null
                : "The application was not granted the " + p.value + " permission.";
    }

    private static Route route(String method, String pattern) {
        return new Route(method, PathPatternParser.defaultInstance.parse(pattern));
    }

    /**
     * An HTTP method and path pattern
     */
    public record Route(String method, PathPattern pattern) {
    }
}
