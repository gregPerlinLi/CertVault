package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.OidcProvider;
import com.gregperlinli.certvault.domain.entities.UserIdentity;
import com.gregperlinli.certvault.mapper.OidcProviderMapper;
import com.gregperlinli.certvault.mapper.UserIdentityMapper;
import com.gregperlinli.certvault.security.OidcProviderService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Sign-in providers managed in the web UI, including a whole sign-in at a provider added while running
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class OidcProviderControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Passw0rd!";
    private static final String SECRET = "s3cret/+value";
    private static final String URI = "/api/v1/superadmin/oidc";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    OidcProviderService providers;
    @Resource
    OidcProviderMapper oidcProviderMapper;
    @Resource
    UserIdentityMapper userIdentityMapper;

    private MockMvc mvc;
    private String username;
    private String token;

    private HttpServer idp;
    private String issuer;
    private RSAKey key;
    /** Nonce for the next ID token, and the client credentials the provider got */
    private final AtomicReference<String> nonce = new AtomicReference<>();
    private final AtomicReference<String> credentials = new AtomicReference<>();
    private final AtomicReference<String> tokenIssuer = new AtomicReference<>();
    /** What the user info endpoint says */
    private final AtomicReference<String> email = new AtomicReference<>();
    private final AtomicReference<List<String>> groups = new AtomicReference<>(List.of());

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        username = "o" + UUID.randomUUID().toString().substring(0, 8);
        userService.createUsers(List.of(new CreateUserDTO(username, "Test User", username + "@test.example", PASSWORD,
                AccountTypeConstant.SUPERADMIN.getAccountType())));
        token = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("username", username, "password", PASSWORD))
                .at("/data/accessToken").asString();

        key = new RSAKeyGenerator(2048).keyID("k1").generate();
        idp = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        issuer = "http://127.0.0.1:" + idp.getAddress().getPort() + "/realm";
        tokenIssuer.set(issuer);
        json("/realm/.well-known/openid-configuration", () -> Map.of("issuer", issuer,
                "authorization_endpoint", issuer + "/auth", "token_endpoint", issuer + "/token",
                "userinfo_endpoint", issuer + "/userinfo", "jwks_uri", issuer + "/certs"));
        json("/realm/certs", () -> new JWKSet(key).toJSONObject());
        email.set(username + "@test.example");
        json("/realm/userinfo", () -> Map.of("sub", "subject-1", "email", email.get(),
                "email_verified", true, "preferred_username", username, "groups", groups.get()));
        idp.createContext("/realm/token", exchange -> {
            credentials.set(exchange.getRequestHeaders().getFirst("Authorization"));
            try {
                SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(),
                        new JWTClaimsSet.Builder().issuer(tokenIssuer.get()).subject("subject-1").audience("cv")
                                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                                .claim("nonce", nonce.get()).build());
                jwt.sign(new RSASSASigner(key));
                respond(exchange, Map.of("access_token", "at", "token_type", "Bearer", "expires_in", 300,
                        "id_token", jwt.serialize()));
            } catch ( com.nimbusds.jose.JOSEException e ) {
                throw new java.io.IOException(e);
            }
        });
        idp.start();
    }

    @AfterEach
    void tearDown() {
        idp.stop(0);
        oidcProviderMapper.delete(null);
        providers.refresh();
    }

    private void json(String path, java.util.function.Supplier<Object> body) {
        idp.createContext(path, exchange -> respond(exchange, body.get()));
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, Object body) throws java.io.IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(body);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private JsonNode call(HttpMethod method, String uri, String token, Object body) throws Exception {
        var req = request(method, uri).header("User-Agent", "Mozilla/5.0 Firefox/140.0");
        if ( token != null ) {
            req.header("Authorization", "Bearer " + token);
        }
        if ( body != null ) {
            req.contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body));
        }
        return MAPPER.readTree(mvc.perform(req).andReturn().getResponse().getContentAsString());
    }

    private static int code(JsonNode r) {
        return r.get("code").asInt();
    }

    private Map<String, Object> draft() {
        return new HashMap<>(Map.of("name", "Campus", "enabled", true, "clientId", "cv", "clientSecret", SECRET,
                "scopes", "openid, email profile", "issuer", issuer, "authorizationUri", issuer + "/auth",
                "tokenUri", issuer + "/token", "userInfoUri", issuer + "/userinfo", "jwkSetUri", issuer + "/certs"));
    }

    private JsonNode save(String id, boolean create, Map<String, Object> draft) throws Exception {
        return call(HttpMethod.PUT, URI + "/" + id, token, Map.of("create", create, "provider", draft, "password", PASSWORD));
    }

    private JsonNode find(String id) throws Exception {
        for ( JsonNode p : call(HttpMethod.GET, URI, token, null).get("data") ) {
            if ( id.equals(p.get("id").asString()) ) {
                return p;
            }
        }
        return null;
    }

    private String buttons() throws Exception {
        return call(HttpMethod.GET, "/api/v1/auth/oauth/provider", null, null).at("/data").toString();
    }

    /** Goes through the redirect to the provider and back */
    private MockHttpServletResponse signIn(String id) throws Exception {
        MockHttpServletResponse start = mvc.perform(get("/oauth2/authorization/" + id)).andReturn().getResponse();
        var query = UriComponentsBuilder.fromUriString(start.getRedirectedUrl()).build().getQueryParams();
        nonce.set(URLDecoder.decode(Objects.requireNonNullElse(query.getFirst("nonce"), ""), StandardCharsets.UTF_8));
        return mvc.perform(get("/api/v1/auth/oauth/callback/" + id).header("User-Agent", "Mozilla/5.0 Firefox/140.0")
                .param("code", "c").param("state", URLDecoder.decode(query.getFirst("state"), StandardCharsets.UTF_8))
                .cookie(start.getCookies())).andReturn().getResponse();
    }

    @Test
    void addedProviderWorksAtOnce() throws Exception {
        JsonNode found = call(HttpMethod.POST, URI + "/discover", token, Map.of("issuer", issuer + "/"));
        assertEquals(issuer + "/token", found.at("/data/tokenUri").asString(), found.toString());
        assertEquals(422, code(call(HttpMethod.POST, URI + "/discover", token, Map.of("issuer", "http://127.0.0.1:1/x"))));

        JsonNode saved = save("campus", true, draft());
        assertEquals(200, code(saved), saved.toString());
        assertEquals("openid,email,profile", saved.at("/data/scopes").asString());
        assertTrue(saved.at("/data/redirectUri").asString().endsWith("/api/v1/auth/oauth/callback/campus"));
        assertTrue(buttons().contains("Campus"));
        // The secret is neither returned nor stored in the clear
        assertFalse(call(HttpMethod.GET, URI, token, null).toString().contains(SECRET));
        OidcProvider row = oidcProviderMapper.selectById("campus");
        assertFalse(row.getClientSecret().contains(SECRET));

        MockHttpServletResponse done = signIn("campus");
        assertEquals("/?oauth=success", done.getRedirectedUrl());
        assertNotNull(done.getCookie("CV_REFRESH"));
        assertEquals("Basic " + Base64.getEncoder().encodeToString(("cv:"
                + java.net.URLEncoder.encode(SECRET, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8)), credentials.get());
        assertEquals(1, find("campus").get("linkedUsers").asInt());

        // An ID token of another issuer is refused
        tokenIssuer.set("http://other.test");
        assertTrue(signIn("campus").getRedirectedUrl().contains("oauth=error"));
        tokenIssuer.set(issuer);

        // Disabled: no button, no way in
        Map<String, Object> off = draft();
        off.put("enabled", false);
        off.remove("clientSecret");
        assertEquals(200, code(save("campus", false, off)));
        assertFalse(buttons().contains("Campus"));
        assertEquals(row.getClientSecret(), oidcProviderMapper.selectById("campus").getClientSecret());

        // Deleting it removes the links, since the identifier could be used for another provider
        assertEquals(200, code(call(HttpMethod.POST, URI + "/campus/delete", token, Map.of("password", PASSWORD))));
        assertNull(find("campus"));
        assertEquals(0, userIdentityMapper.selectCount(new QueryWrapper<UserIdentity>().eq("provider", "campus")));
    }

    @Test
    void takesOverGroupsWhenTurnedOn() throws Exception {
        String member = "g" + username;
        userService.createUsers(List.of(new CreateUserDTO(member.substring(0, 9), "Member", "member-" + username + "@test.example",
                PASSWORD, 1)));
        String name = member.substring(0, 9);
        email.set("member-" + username + "@test.example");
        groups.set(List.of("/pki", "/staff"));
        Map<String, Object> draft = draft();
        assertEquals(200, code(save("campus", true, draft)));
        JsonNode group = call(HttpMethod.POST, "/api/v1/superadmin/group", token, Map.of("group", Map.of("name",
                "PKI " + username, "role", 2, "mappings", List.of(Map.of("provider", "campus", "name", "/pki")))));
        assertEquals(200, code(group), group.toString());

        assertEquals("/?oauth=success", signIn("campus").getRedirectedUrl());
        assertEquals(1, userService.getOwnProfile(name).getRole(), "off by default");
        draft.put("groupSync", true);
        draft.remove("clientSecret");
        assertEquals("groups", save("campus", false, draft).at("/data/groupClaim").asString());
        assertEquals("/?oauth=success", signIn("campus").getRedirectedUrl());
        assertEquals(2, userService.getOwnProfile(name).getRole());
        assertEquals(List.of("PKI " + username), userService.getOwnProfile(name).getGroups());

        groups.set(List.of("/staff"));
        signIn("campus");
        assertEquals(1, userService.getOwnProfile(name).getRole());
        groups.set(List.of("/pki"));
        signIn("campus");
        assertEquals(2, userService.getOwnProfile(name).getRole());
        draft.put("groupSync", false);
        assertEquals(200, code(save("campus", false, draft)));
        assertEquals(1, userService.getOwnProfile(name).getRole(), "nothing would end it any more");
    }

    @Test
    void replacesAndRestoresTheEnvironment() throws Exception {
        JsonNode env = find("oidc");
        assertEquals("ENVIRONMENT", env.get("source").asString());
        assertTrue(env.get("hasSecret").asBoolean());
        assertEquals(422, code(save("oidc", true, draft())));
        // Its secret must not be sent to a server chosen in the web UI
        Map<String, Object> moved = draft();
        moved.remove("clientSecret");
        assertEquals(422, code(save("oidc", false, moved)));
        Map<String, Object> renamed = draft();
        renamed.remove("clientSecret");
        renamed.put("name", "Renamed");
        renamed.put("tokenUri", env.get("tokenUri").asString());
        assertEquals(200, code(save("oidc", false, renamed)));
        assertEquals("REPLACED", find("oidc").get("source").asString());
        assertEquals("changeme", providers.findByRegistrationId("oidc").getClientSecret());
        assertTrue(buttons().contains("Renamed"));
        assertEquals(200, code(call(HttpMethod.POST, URI + "/oidc/delete", token, Map.of("password", PASSWORD))));
        assertEquals("ENVIRONMENT", find("oidc").get("source").asString());
        assertEquals("cert-vault", providers.findByRegistrationId("oidc").getClientId());
        assertEquals(404, code(call(HttpMethod.POST, URI + "/oidc/delete", token, Map.of("password", PASSWORD))));
    }

    @Test
    void refusesInvalidInput() throws Exception {
        assertEquals(403, code(call(HttpMethod.PUT, URI + "/campus", token,
                Map.of("create", true, "provider", draft(), "password", "wrong"))));
        assertEquals(422, code(save("Campus!", true, draft())));
        assertEquals(404, code(save("campus", false, draft())));
        for ( var bad : Map.of("tokenUri", "idp.test/token", "jwkSetUri", "", "name", " ", "authMethod", "none",
                "logo", "javascript:alert(1)").entrySet() ) {
            Map<String, Object> d = draft();
            d.put(bad.getKey(), bad.getValue());
            assertEquals(422, code(save("campus", true, d)), bad.getKey());
        }
        // Plain OAuth2 needs no keys, but a user info endpoint
        Map<String, Object> plain = draft();
        plain.put("scopes", "user:email");
        plain.put("jwkSetUri", "");
        plain.put("userInfoUri", "");
        assertEquals(422, code(save("github", true, plain)));
        plain.put("userInfoUri", issuer + "/userinfo");
        assertEquals(200, code(save("github", true, plain)));

        String admin = "a" + UUID.randomUUID().toString().substring(0, 8);
        userService.createUsers(List.of(new CreateUserDTO(admin, "Admin", admin + "@test.example", PASSWORD,
                AccountTypeConstant.ADMIN.getAccountType())));
        String adminToken = call(HttpMethod.POST, "/api/v1/auth/login", null,
                Map.of("username", admin, "password", PASSWORD)).at("/data/accessToken").asString();
        assertEquals(403, code(call(HttpMethod.GET, URI, adminToken, null)));
    }
}
