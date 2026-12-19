package com.gregperlinli.certvault.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import jakarta.annotation.Resource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every API an API token can reach is covered by exactly one permission, and the rules of the two levels
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class TokenPermissionTest {

    /** Reachable only with an interactive login, never with an API token (see WebSecurityConfig) */
    private static final List<String> SESSION_ONLY = List.of("/api/{v}/user/token", "/api/{v}/superadmin/token",
            "/api/{v}/user/session", "/api/{v}/user/logout");

    @Resource
    RequestMappingHandlerMapping mapping;

    private static String sample(String pattern) {
        return pattern.replace("{uuid}", "3885be11-4084-4538-9fa0-70ffe4c4cbe0").replace("{username}", "bob")
                .replace("{v}", "v1").replaceAll("\\{[^}]+}", "x");
    }

    @Test
    void everyTokenReachableApiHasOnePermission() {
        List<String> missing = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> e : mapping.getHandlerMethods().entrySet()) {
            for (String pattern : e.getKey().getPatternValues()) {
                String path = pattern.replaceFirst("^/api/v1/", "/api/{v}/");
                if ( !path.matches("/api/\\{v}/(user|admin|superadmin)(/.*)?") ) {
                    continue;
                }
                if ( SESSION_ONLY.stream().anyMatch(path::startsWith) || path.equals("/api/{v}/user/profile")
                        && !e.getKey().getMethodsCondition().getMethods().iterator().next().name().equals("GET") ) {
                    continue;
                }
                for (var method : e.getKey().getMethodsCondition().getMethods()) {
                    String concrete = sample(path);
                    TokenPermission p = TokenPermission.match(method.name(), concrete);
                    if ( p == null ) {
                        missing.add(method + " " + pattern);
                    }
                }
            }
        }
        assertTrue(missing.isEmpty(), "APIs without a token permission: " + missing);
    }

    @Test
    void routesDoNotOverlap() {
        // The SSL list (GET /user/cert/ssl) and a single certificate's routes are distinct
        assertEquals(TokenPermission.SSL_ISSUE, TokenPermission.match("POST", "/api/v1/user/cert/ssl"));
        assertEquals(TokenPermission.SSL_RENEW, TokenPermission.match("PUT", "/api/v1/user/cert/ssl/abc"));
        assertEquals(TokenPermission.SSL_DELETE, TokenPermission.match("DELETE", "/api/v1/user/cert/ssl/abc"));
        assertEquals(TokenPermission.SSL_REVOKE, TokenPermission.match("POST", "/api/v1/user/cert/ssl/abc/revoke"));
        assertEquals(TokenPermission.SSL_PRIVKEY, TokenPermission.match("POST", "/api/v1/user/cert/ssl/abc/privkey"));
        assertEquals(TokenPermission.SSL_READ, TokenPermission.match("GET", "/api/v1/user/cert/ssl/count"));
        assertEquals(TokenPermission.CA_MANAGE, TokenPermission.match("POST", "/api/v1/admin/cert/ca/import"));
        assertEquals(TokenPermission.BINDING, TokenPermission.match("POST", "/api/v1/admin/cert/ca/bind/create"));
        assertEquals(TokenPermission.TOOLS, TokenPermission.match("POST", "/api/v1/user/cert/convert/pem/to/pfx"));
    }

    private static String deny(Set<String> scopes, Set<String> perms, String method, String path) {
        return TokenPermission.deny(scopes, perms, method, path);
    }

    @Test
    void scopesOnlyBehaveAsBefore() {
        Set<String> rw = Set.of("read", "write");
        assertNull(deny(rw, Set.of(), "GET", "/api/v1/user/cert/ssl"));
        assertNull(deny(rw, Set.of(), "POST", "/api/v1/user/cert/ssl"));
        assertNull(deny(rw, Set.of(), "DELETE", "/api/v1/user/cert/ssl/abc"));
        // ...except private keys, which are never implied
        assertNotNull(deny(rw, Set.of(), "POST", "/api/v1/user/cert/ssl/abc/privkey"));
        assertNotNull(deny(Set.of("read", "write", "admin"), Set.of(), "POST", "/api/v1/admin/cert/ca/abc/privkey"));
        // Paths outside the guarded areas are untouched
        assertNull(deny(Set.of("read"), Set.of(), "POST", "/api/v1/auth/login"));
    }

    @Test
    void permissionsNarrowTheirScope() {
        Set<String> rw = Set.of("read", "write");
        Set<String> issueOnly = Set.of("ssl:issue", "ssl:read");
        assertNull(deny(rw, issueOnly, "POST", "/api/v1/user/cert/ssl"));
        assertNull(deny(rw, issueOnly, "GET", "/api/v1/user/cert/ssl/abc/cer"));
        assertNotNull(deny(rw, issueOnly, "DELETE", "/api/v1/user/cert/ssl/abc"));
        assertNotNull(deny(rw, issueOnly, "GET", "/api/v1/user/cert/ca"), "read was narrowed to ssl:read");
        // A scope without any of its permissions keeps all of them
        Set<String> writeNarrowed = Set.of("ssl:renew");
        assertNull(deny(rw, writeNarrowed, "GET", "/api/v1/user/cert/ca"));
        assertNull(deny(rw, writeNarrowed, "PUT", "/api/v1/user/cert/ssl/abc"));
        assertNotNull(deny(rw, writeNarrowed, "POST", "/api/v1/user/cert/ssl"));
        // Private keys only add, they do not narrow
        Set<String> withKey = Set.of("ssl:privkey");
        assertNull(deny(rw, withKey, "POST", "/api/v1/user/cert/ssl/abc/privkey"));
        assertNull(deny(rw, withKey, "DELETE", "/api/v1/user/cert/ssl/abc"));
        assertNotNull(deny(Set.of("read"), withKey, "POST", "/api/v1/user/cert/ssl/abc/privkey"),
                "an explicit permission still needs its scope");
        // Unknown APIs are closed once a token is narrowed
        assertNotNull(deny(rw, issueOnly, "GET", "/api/v1/user/cert/new-thing"));
    }

    @Test
    void parseAndJoinKeepDeclarationOrder() {
        assertEquals("ssl:read,ssl:issue,ca:privkey", TokenPermission.join(Set.of("ca:privkey", "ssl:issue", "ssl:read")));
        assertEquals(Set.of("ssl:read", "tools"), TokenPermission.parse("tools, bogus ,ssl:read"));
        assertTrue(TokenPermission.parse("").isEmpty());
    }
}
