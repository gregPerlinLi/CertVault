package com.gregperlinli.certvault.oauth;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.OAuthAuthorization;
import com.gregperlinli.certvault.domain.entities.OAuthClient;
import com.gregperlinli.certvault.domain.entities.OAuthRefreshHistory;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.mapper.*;
import com.gregperlinli.certvault.mcp.McpTestSupport;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * The OAuth authorization server end to end: discovery, registration, consent, tokens, rotation and revocation, for
 * AI clients on the MCP endpoint and the CLI on the REST API
 *
 * @author gregPerlinLi
 */
@SpringBootTest(properties = {"mcp.enabled=true", "oauth-server.enabled=true", "oauth-server.issuer=https://cv.test",
        "oauth-server.dcr.limit-per-hour=1000"})
@ActiveProfiles("ci")
class OAuthFlowTest extends McpTestSupport {

    private static final String ISSUER = "https://cv.test";
    private static final String CALLBACK = "http://127.0.0.1:53111/callback";
    private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    private static final String DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    UserMapper userMapper;
    @Resource
    OAuthAuthorizationMapper authorizations;
    @Resource
    OAuthRefreshHistoryMapper history;
    @Resource
    OAuthClientMapper clientMapper;
    @Resource
    OAuthGrantService grants;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditLogMapper auditLogMapper;
    @MockitoSpyBean
    ClientMetadataFetcher fetcher;

    private String ip;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        users(userService);
        ip = "203.0.113." + new Random().nextInt(1, 250) + UUID.randomUUID();
    }

    private static String challenge() throws Exception {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII)));
    }

    private String register() throws Exception {
        MockHttpServletResponse r = mvc.perform(post("/oauth/register").contentType(MediaType.APPLICATION_JSON)
                .content(MAPPER.writeValueAsString(Map.of("client_name", "Test AI", "redirect_uris",
                        List.of("http://127.0.0.1/callback"))))).andReturn().getResponse();
        assertEquals(201, r.getStatus(), r.getContentAsString());
        return MAPPER.readTree(r.getContentAsString()).get("client_id").asString();
    }

    private Map<String, String> authorizeParams(String client) throws Exception {
        return new LinkedHashMap<>(Map.of("response_type", "code", "client_id", client, "redirect_uri", CALLBACK,
                "state", "st&te=1", "code_challenge", challenge(), "code_challenge_method", "S256"));
    }

    /** Location the browser is sent to */
    private String authorize(Map<String, String> params) throws Exception {
        var req = get("/oauth/authorize").with(r -> { r.setRemoteAddr(ip); return r; });
        params.forEach(req::queryParam);
        MockHttpServletResponse r = mvc.perform(req).andReturn().getResponse();
        assertEquals(302, r.getStatus(), r.getContentAsString());
        return r.getRedirectedUrl();
    }

    private static Map<String, String> query(String url) {
        Map<String, String> m = new HashMap<>();
        UriComponentsBuilder.fromUriString(url).build().getQueryParams()
                .forEach((k, v) -> m.put(k, URLDecoder.decode(v.getFirst(), StandardCharsets.UTF_8)));
        return m;
    }

    private String ticket(Map<String, String> params) throws Exception {
        String location = authorize(params);
        assertTrue(location.startsWith(ISSUER + "/oauth/consent?"), location);
        return query(location).get("state");
    }

    private JsonNode answer(String account, String ticket, boolean approve, String... scopes) throws Exception {
        return rest(post("/api/v1/user/oauth/request/" + ticket), login(account),
                Map.of("approve", approve, "scopes", List.of(scopes)));
    }

    private MockHttpServletResponse form(String path, Map<String, String> params) throws Exception {
        var req = post(path).contentType(MediaType.APPLICATION_FORM_URLENCODED).with(r -> { r.setRemoteAddr(ip); return r; });
        params.forEach(req::param);
        return mvc.perform(req).andReturn().getResponse();
    }

    private JsonNode token(int status, Map<String, String> params) throws Exception {
        MockHttpServletResponse r = form("/oauth/token", params);
        assertEquals(status, r.getStatus(), r.getContentAsString());
        return MAPPER.readTree(r.getContentAsString());
    }

    private Map<String, String> exchange(String client, String code) {
        return new HashMap<>(Map.of("grant_type", "authorization_code", "client_id", client, "code", code,
                "redirect_uri", CALLBACK, "code_verifier", VERIFIER));
    }

    private JsonNode refresh(int status, String client, String token) throws Exception {
        return token(status, Map.of("grant_type", "refresh_token", "client_id", client, "refresh_token", token));
    }

    private String code(String client, String account, String... scopes) throws Exception {
        JsonNode r = answer(account, ticket(authorizeParams(client)), true, scopes);
        assertEquals(200, r.get("code").asInt(), r.toString());
        return query(r.at("/data/redirectUrl").asString()).get("code");
    }

    private JsonNode tokens(String client, String account, String... scopes) throws Exception {
        return token(200, exchange(client, code(client, account, scopes)));
    }

    private MockHttpServletResponse mcp(String bearer, String method, Object params) throws Exception {
        var req = post("/mcp").contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .content(MAPPER.writeValueAsString(Map.of("jsonrpc", "2.0", "id", 1, "method", method, "params", params)));
        if ( bearer != null ) {
            req.header("Authorization", "Bearer " + bearer);
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    private int status(String path, String bearer) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + bearer)).andReturn().getResponse().getStatus();
    }

    @Test
    void discovery() throws Exception {
        MockHttpServletResponse r = mcp(null, "tools/list", Map.of());
        assertEquals(401, r.getStatus());
        String header = r.getHeader("WWW-Authenticate");
        assertTrue(header.contains("resource_metadata=\"" + ISSUER + "/.well-known/oauth-protected-resource/mcp\""), header);
        r = mcp("cvo_nonsense", "tools/list", Map.of());
        assertEquals(401, r.getStatus());
        assertTrue(r.getHeader("WWW-Authenticate").contains("invalid_token"), "clients refresh or sign in again");

        JsonNode resource = MAPPER.readTree(mvc.perform(get("/.well-known/oauth-protected-resource/mcp")).andReturn()
                .getResponse().getContentAsString());
        assertEquals(ISSUER + "/mcp", resource.get("resource").asString());
        assertEquals(ISSUER, resource.at("/authorization_servers/0").asString());

        JsonNode as = MAPPER.readTree(mvc.perform(get("/.well-known/oauth-authorization-server")).andReturn()
                .getResponse().getContentAsString());
        assertEquals(ISSUER, as.get("issuer").asString(), as.toString());
        assertEquals(ISSUER + "/oauth/authorize", as.get("authorization_endpoint").asString());
        assertEquals(ISSUER + "/oauth/register", as.get("registration_endpoint").asString());
        assertEquals("[\"S256\"]", as.get("code_challenge_methods_supported").toString());
        assertEquals("[\"none\"]", as.get("token_endpoint_auth_methods_supported").toString());
        assertTrue(as.get("client_id_metadata_document_supported").asBoolean());
        assertTrue(as.get("authorization_response_iss_parameter_supported").asBoolean());
        assertFalse(as.has("jwks_uri"));
        // Documents that do not exist are not answered with the web UI
        assertEquals(404, mvc.perform(get("/.well-known/openid-configuration")).andReturn().getResponse().getStatus());
    }

    @Test
    void aiClientFromConsentToRevocation() throws Exception {
        String client = register();
        Map<String, String> params = authorizeParams(client);
        params.put("resource", ISSUER + "/mcp");
        params.put("scope", "ssl:read ssl:issue tools unknown:scope");
        String ticket = ticket(params);
        String session = login(user);
        JsonNode asked = rest(get("/api/v1/user/oauth/request/" + ticket), session, null).get("data");
        assertEquals("Test AI", asked.get("clientName").asString(), asked.toString());
        assertFalse(asked.get("official").asBoolean());
        assertTrue(asked.get("local").asBoolean());
        assertEquals("[\"ssl:read\",\"ssl:issue\",\"tools\"]", asked.get("scopes").toString());

        // Only requested permissions, and at least one
        assertEquals(422, answer(user, ticket, true, "ca:read").get("code").asInt());
        assertEquals(422, answer(user, ticket, true).get("code").asInt());
        JsonNode done = answer(user, ticket, true, "ssl:read");
        String url = done.at("/data/redirectUrl").asString();
        assertTrue(url.startsWith(CALLBACK + "?code="), url);
        assertEquals("st&te=1", query(url).get("state"));
        assertEquals(ISSUER, query(url).get("iss"));
        assertEquals(404, answer(user, ticket, true, "ssl:read").get("code").asInt(), "answered once");

        Map<String, String> exchange = exchange(client, query(url).get("code"));
        exchange.put("resource", ISSUER + "/mcp");
        JsonNode t = token(200, exchange);
        String access = t.get("access_token").asString();
        assertEquals("ssl:read", t.get("scope").asString());
        assertEquals("Bearer", t.get("token_type").asString());

        MockHttpServletResponse list = mcp(access, "tools/list", Map.of());
        assertEquals(200, list.getStatus(), list.getContentAsString());
        assertTrue(list.getContentAsString().contains("\"list_ssl_certs\""));
        assertFalse(list.getContentAsString().contains("\"issue_ssl_cert\""), "not granted");
        assertFalse(list.getContentAsString().contains("\"list_cas\""), "nothing is implied by the granted ones");
        // Bound to the MCP endpoint
        assertEquals(401, status("/api/v1/user/cert/ssl", access));

        // The refresh token is replaced on every use, also when the client repeats its original scopes
        JsonNode t2 = token(200, Map.of("grant_type", "refresh_token", "client_id", client,
                "refresh_token", t.get("refresh_token").asString(), "scope", "ssl:read ssl:issue tools"));
        assertEquals("ssl:read", t2.get("scope").asString());
        assertNotEquals(t.get("refresh_token"), t2.get("refresh_token"));
        assertEquals(401, mcp(access, "tools/list", Map.of()).getStatus(), "replaced by the new access token");
        assertEquals(200, mcp(t2.get("access_token").asString(), "tools/list", Map.of()).getStatus());

        // Nothing is stored in the clear
        OAuthAuthorization row = authorizations.selectOne(new QueryWrapper<OAuthAuthorization>().eq("username", user));
        assertEquals(AuthUtils.sha256(t2.get("access_token").asString()), row.getAccessHash());

        // The user sees and revokes it; others cannot
        JsonNode apps = rest(get("/api/v1/user/oauth/app"), session, null);
        assertEquals("Test AI", apps.at("/data/list/0/clientName").asString(), apps.toString());
        String id = apps.at("/data/list/0/id").asString();
        assertEquals(404, rest(delete("/api/v1/user/oauth/app/" + id), login(other), null).get("code").asInt());
        assertEquals(0, rest(get("/api/v1/user/oauth/app"), login(other), null).at("/data/total").asInt());
        assertEquals(200, rest(delete("/api/v1/user/oauth/app/" + id), session, null).get("code").asInt());
        assertEquals(401, mcp(t2.get("access_token").asString(), "tools/list", Map.of()).getStatus());
        assertEquals("invalid_grant", refresh(400, client, t2.get("refresh_token").asString()).get("error").asString());

        auditRecorder.flush();
        List<String> actions = auditLogMapper.selectList(new QueryWrapper<AuditLog>().eq("target_id", id).orderByAsc("id"))
                .stream().map(AuditLog::getAction).toList();
        assertEquals(List.of("OAUTH_AUTHORIZE", "OAUTH_REVOKE"), actions.stream().distinct().toList());
    }

    @Test
    void oauthCallsNameTheApplicationInTheAuditLog() throws Exception {
        String ca = boundCa(user);
        String access = tokens(register(), user, "ca:read", "ssl:issue", "ssl:read").get("access_token").asString();
        MockHttpServletResponse r = mcp(access, "tools/call", Map.of("name", "issue_ssl_cert", "arguments",
                Map.of("caUuid", ca, "commonName", "oauth.example", "expiry", 5)));
        String uuid = MAPPER.readTree(r.getContentAsString()).at("/result/structuredContent/uuid").asString();
        auditRecorder.flush();
        AuditLog issue = auditLogMapper.selectOne(new QueryWrapper<AuditLog>().eq("target_id", uuid).eq("action", "SSL_ISSUE"));
        assertEquals("MCP", issue.getClient());
        assertEquals("Test AI", issue.getClientName());
        assertEquals(user, issue.getActorUsername());
    }

    @Test
    void refusedAuthorizationRequests() throws Exception {
        String client = register();
        // Never redirect to an address that is not registered, or for an unknown client
        Map<String, String> p = authorizeParams(client);
        p.put("redirect_uri", "https://evil.example/cb");
        assertEquals(ISSUER + "/oauth/consent?error=invalid_redirect_uri", authorize(p));
        p = authorizeParams("dcr_unknown");
        assertEquals(ISSUER + "/oauth/consent?error=invalid_client", authorize(p));
        // Other errors go back to the client, with the issuer
        p = authorizeParams(client);
        p.remove("code_challenge");
        p.remove("code_challenge_method");
        assertEquals("invalid_request", query(authorize(p)).get("error"), "PKCE is required");
        p = authorizeParams(client);
        p.put("code_challenge_method", "plain");
        assertEquals("invalid_request", query(authorize(p)).get("error"));
        p = authorizeParams(client);
        p.put("resource", ISSUER + "/api");
        Map<String, String> q = query(authorize(p));
        assertEquals("invalid_target", q.get("error"));
        assertEquals(ISSUER, q.get("iss"));
        p = authorizeParams(client);
        p.put("scope", "ca:manage");
        assertEquals("invalid_scope", query(authorize(p)).get("error"));
        // The user says no
        JsonNode denied = answer(user, ticket(authorizeParams(client)), false);
        assertEquals("access_denied", query(denied.at("/data/redirectUrl").asString()).get("error"));
        // Tokens cannot authorize applications
        String api = token(user, List.of("read", "write"), List.of());
        assertEquals(403, status("/api/v1/user/oauth/app", api));
        // Expired requests are gone
        String ticket = ticket(authorizeParams(client));
        authorizations.update(null, new UpdateWrapper<OAuthAuthorization>().eq("state_hash", AuthUtils.sha256(ticket))
                .set("expires_at", LocalDateTime.now().minusSeconds(1)));
        assertEquals(404, answer(user, ticket, true, "ssl:read").get("code").asInt());
    }

    @Test
    void codesAreBoundAndUsedOnce() throws Exception {
        String client = register();
        String code = code(client, user, "ssl:read");
        Map<String, String> wrong = exchange(client, code);
        wrong.put("code_verifier", "x".repeat(43));
        assertEquals("invalid_grant", token(400, wrong).get("error").asString());
        wrong = exchange(client, code);
        wrong.put("redirect_uri", "http://127.0.0.1:1/callback");
        assertEquals("invalid_grant", token(400, wrong).get("error").asString());
        wrong = exchange(client, code);
        wrong.put("resource", "https://other.example/mcp");
        assertEquals("invalid_target", token(400, wrong).get("error").asString());

        JsonNode t = token(200, exchange(client, code));
        // Used again: someone else may have it, so everything issued from it ends
        assertEquals("invalid_grant", token(400, exchange(client, code)).get("error").asString());
        assertEquals(401, mcp(t.get("access_token").asString(), "tools/list", Map.of()).getStatus());

        // Another client cannot use the code
        String code2 = code(client, user, "ssl:read");
        token(400, exchange(register(), code2));

        String expired = code(client, user, "ssl:read");
        authorizations.update(null, new UpdateWrapper<OAuthAuthorization>().eq("code_hash", AuthUtils.sha256(expired))
                .set("approved_at", LocalDateTime.now().minusMinutes(5)).set("code_expires_at", LocalDateTime.now().minusMinutes(3)));
        assertEquals("invalid_grant", token(400, exchange(client, expired)).get("error").asString());
    }

    @Test
    void replayedRefreshTokensEndTheAuthorization() throws Exception {
        String client = register();
        JsonNode t1 = tokens(client, user, "ssl:read");
        String old = t1.get("refresh_token").asString();
        JsonNode t2 = refresh(200, client, old);
        // Right after the rotation it is a retry: refused, nothing else
        refresh(400, client, old);
        assertEquals(200, mcp(t2.get("access_token").asString(), "tools/list", Map.of()).getStatus());
        history.update(null, new UpdateWrapper<OAuthRefreshHistory>().eq("token_hash", AuthUtils.sha256(old))
                .set("used_at", LocalDateTime.now().minusMinutes(5)));
        refresh(400, client, old);
        assertEquals(401, mcp(t2.get("access_token").asString(), "tools/list", Map.of()).getStatus());
        refresh(400, client, t2.get("refresh_token").asString());
        auditRecorder.flush();
        assertEquals(1, auditLogMapper.selectCount(new QueryWrapper<AuditLog>().eq("action", "OAUTH_REUSE")
                .eq("actor_username", user)));
        // Another client cannot refresh
        refresh(400, register(), tokens(client, user, "ssl:read").get("refresh_token").asString());
    }

    @Test
    void concurrentExchangesIssueTokensOnce() throws Exception {
        String client = register();
        String first = tokens(client, user, "ssl:read").get("refresh_token").asString();
        try ( var pool = Executors.newFixedThreadPool(6) ) {
            Callable<Integer> call = () -> form("/oauth/token", Map.of("grant_type", "refresh_token", "client_id", client,
                    "refresh_token", first)).getStatus();
            int ok = 0;
            for ( var f : pool.invokeAll(Collections.nCopies(6, call)) ) {
                int status = f.get();
                assertTrue(status == 200 || status == 400, "status " + status);
                ok += status == 200 ? 1 : 0;
            }
            assertEquals(1, ok);
        }
    }

    @Test
    void clientsCanRevokeTheirTokens() throws Exception {
        String client = register();
        JsonNode t = tokens(client, user, "ssl:read");
        String refresh = t.get("refresh_token").asString();
        assertEquals(400, form("/oauth/revoke", Map.of("client_id", register(), "token", refresh)).getStatus() / 100 * 100);
        assertEquals(200, form("/oauth/revoke", Map.of("client_id", client, "token", refresh)).getStatus());
        assertEquals(401, mcp(t.get("access_token").asString(), "tools/list", Map.of()).getStatus());
        assertEquals(200, form("/oauth/revoke", Map.of("client_id", client, "token", "unknown")).getStatus());
    }

    @Test
    void metadataDocumentClients() throws Exception {
        String id = "https://ai.example/" + UUID.randomUUID() + ".json";
        doReturn(new ClientMetadataFetcher.Document("Doc AI", null, List.of("http://127.0.0.1/callback"), Duration.ofHours(1)))
                .when(fetcher).fetch(id);
        JsonNode asked = rest(get("/api/v1/user/oauth/request/" + ticket(authorizeParams(id))), login(user), null).get("data");
        assertEquals("ai.example", asked.get("clientHost").asString());
        assertEquals(200, mcp(tokens(id, user, "ssl:read").get("access_token").asString(), "tools/list", Map.of()).getStatus());
        verify(fetcher, times(1)).fetch(id);
        // A document that is due but unreachable keeps working for a while
        clientMapper.update(null, new UpdateWrapper<OAuthClient>().eq("client_id", id).set("expires_at", LocalDateTime.now().minusHours(1)));
        doThrow(new java.io.IOException("down")).when(fetcher).fetch(id);
        ticket(authorizeParams(id));
        clientMapper.update(null, new UpdateWrapper<OAuthClient>().eq("client_id", id).set("expires_at", LocalDateTime.now().minusDays(30)));
        assertTrue(authorize(authorizeParams(id)).endsWith("error=invalid_client"));
    }

    @Test
    void registrationRejectsUnsafeRedirects() throws Exception {
        for ( Object uris : List.of(List.of("http://evil.example/cb"), List.of("javascript:alert(1)"), List.of()) ) {
            MockHttpServletResponse r = mvc.perform(post("/oauth/register").contentType(MediaType.APPLICATION_JSON)
                    .content(MAPPER.writeValueAsString(Map.of("client_name", "x", "redirect_uris", uris)))).andReturn().getResponse();
            assertEquals(400, r.getStatus());
            assertTrue(r.getContentAsString().contains("invalid_redirect_uri"));
        }
        assertEquals(400, mvc.perform(post("/oauth/register").contentType(MediaType.APPLICATION_JSON).content("nope"))
                .andReturn().getResponse().getStatus());
    }

    @Test
    void cliThroughTheBrowser() throws Exception {
        String cli = OAuthResources.CLI_CLIENT_ID;
        Map<String, String> p = authorizeParams(cli);
        // Admin permissions are only offered to admins, CA private keys to nobody
        JsonNode forUser = rest(get("/api/v1/user/oauth/request/" + ticket(p)), login(user), null).get("data");
        assertTrue(forUser.get("official").asBoolean());
        assertFalse(forUser.get("scopes").toString().contains("ca:manage"));
        String ticket = ticket(p);
        JsonNode forAdmin = rest(get("/api/v1/user/oauth/request/" + ticket), login(admin), null).get("data");
        assertTrue(forAdmin.get("scopes").toString().contains("ca:manage"));
        assertFalse(forAdmin.get("scopes").toString().contains("ca:privkey"));
        assertFalse(forAdmin.get("scopes").toString().contains("users:manage"), "superadmins only");

        String access = tokens(cli, admin, "profile:read", "ssl:read", "ca:view").get("access_token").asString();
        assertEquals(200, status("/api/v1/user/profile", access));
        assertEquals(200, status("/api/v1/admin/cert/ca", access));
        assertEquals(403, status("/api/v1/user/cert/ca", access), "ca:read was not granted");
        assertEquals(403, status("/api/v1/user/token", access), "credentials are managed in the web UI");
        assertEquals(403, status("/api/v1/user/oauth/app", access));
        assertEquals(401, mcp(access, "tools/list", Map.of()).getStatus(), "bound to the REST API");
        // Demoted: the admin permission no longer works
        userMapper.update(null, new UpdateWrapper<User>().eq("username", admin).set("role", 1));
        assertEquals(403, status("/api/v1/admin/cert/ca", access));
        assertEquals(200, status("/api/v1/user/cert/ssl", access));
    }

    @Test
    void cliWithADeviceCode() throws Exception {
        String cli = OAuthResources.CLI_CLIENT_ID;
        MockHttpServletResponse r = form("/oauth/device_authorization", Map.of("client_id", cli, "scope", "profile:read ssl:read"));
        assertEquals(200, r.getStatus(), r.getContentAsString());
        JsonNode d = MAPPER.readTree(r.getContentAsString());
        assertEquals(ISSUER + "/device", d.get("verification_uri").asString());
        Map<String, String> poll = Map.of("grant_type", DEVICE_GRANT, "client_id", cli, "device_code", d.get("device_code").asString());
        assertEquals("authorization_pending", token(400, poll).get("error").asString());
        assertEquals("slow_down", token(400, poll).get("error").asString());

        String code = d.get("user_code").asString();
        String session = login(user);
        JsonNode asked = rest(get("/api/v1/user/oauth/device/" + code.toLowerCase().replace("-", "")), session, null).get("data");
        assertTrue(asked.get("device").asBoolean(), asked.toString());
        assertEquals(ip, asked.get("requestIp").asString());
        assertEquals(200, rest(post("/api/v1/user/oauth/device/" + code), session,
                Map.of("approve", true, "scopes", List.of("profile:read"))).get("code").asInt());
        JsonNode t = token(200, poll);
        assertEquals("profile:read", t.get("scope").asString());
        assertEquals(200, status("/api/v1/user/profile", t.get("access_token").asString()));
        token(400, poll);

        // Refused
        d = MAPPER.readTree(form("/oauth/device_authorization", Map.of("client_id", cli)).getContentAsString());
        rest(post("/api/v1/user/oauth/device/" + d.get("user_code").asString()), session, Map.of("approve", false, "scopes", List.of()));
        assertEquals("access_denied", token(400, Map.of("grant_type", DEVICE_GRANT, "client_id", cli,
                "device_code", d.get("device_code").asString())).get("error").asString());

        // Only the CLI, and codes cannot be guessed
        assertEquals(400, form("/oauth/device_authorization", Map.of("client_id", register())).getStatus());
        for ( int i = 0; i < 10; i++ ) {
            assertEquals(404, rest(get("/api/v1/user/oauth/device/BBBB-BBBB"), session, null).get("code").asInt());
        }
        assertEquals(429, rest(get("/api/v1/user/oauth/device/BBBB-BBBB"), session, null).get("code").asInt());
    }

    @Test
    void deletedUsersAndCleanup() throws Exception {
        String client = register();
        String access = tokens(client, user, "ssl:read").get("access_token").asString();
        grants.revokeUser(userMapper.selectOne(new QueryWrapper<User>().eq("username", user)).getId());
        assertEquals(401, mcp(access, "tools/list", Map.of()).getStatus());

        String unused = register(), used = register();
        tokens(used, other, "ssl:read");
        clientMapper.update(null, new UpdateWrapper<OAuthClient>().in("client_id", unused, used)
                .set("created_at", LocalDateTime.now().minusDays(30)));
        authorizations.update(null, new UpdateWrapper<OAuthAuthorization>().eq("username", user)
                .set("expires_at", LocalDateTime.now().minusDays(2)));
        grants.purge();
        assertEquals(0, authorizations.selectCount(new QueryWrapper<OAuthAuthorization>().eq("username", user)));
        assertFalse(clientMapper.exists(new QueryWrapper<OAuthClient>().eq("client_id", unused)));
        assertTrue(clientMapper.exists(new QueryWrapper<OAuthClient>().eq("client_id", used)));
    }
}
