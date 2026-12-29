package com.gregperlinli.certvault.mcp;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.PrivkeyTicket;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.mapper.PrivkeyTicketMapper;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * The MCP endpoint with the session-less 2025 protocol: who gets in, which tools each token sees and may call,
 * private keys only through one-time links, audit entries and rate limits
 *
 * @author gregPerlinLi
 */
@SpringBootTest(properties = {"mcp.enabled=true", "mcp.protocol=stateless", "mcp.rate-limit-per-minute=1000",
        "mcp.issue-rate-limit-per-minute=3"})
@ActiveProfiles("ci")
class McpStatelessFlowTest extends McpTestSupport {

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditLogMapper auditLogMapper;
    @Resource
    PrivkeyTicketMapper privkeyTicketMapper;
    @Resource
    com.gregperlinli.certvault.config.properties.McpProperties mcpProperties;

    private int id;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        users(userService);
    }

    private MockHttpServletResponse raw(String bearer, String method, Object params, String origin) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jsonrpc", "2.0");
        body.put("id", ++id);
        body.put("method", method);
        body.put("params", params == null ? Map.of() : params);
        var req = post("/mcp").contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .header("User-Agent", "claude-code/2.1.0")
                .content(MAPPER.writeValueAsString(body));
        if ( bearer != null ) {
            req.header("Authorization", "Bearer " + bearer);
        }
        if ( origin != null ) {
            req.header("Origin", origin);
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    private JsonNode rpc(String bearer, String method, Object params) throws Exception {
        MockHttpServletResponse r = raw(bearer, method, params, null);
        assertEquals(200, r.getStatus(), r.getContentAsString());
        return MAPPER.readTree(r.getContentAsString());
    }

    private List<String> toolNames(String bearer) throws Exception {
        List<String> names = new ArrayList<>();
        rpc(bearer, "tools/list", null).at("/result/tools").forEach(t -> names.add(t.get("name").asString()));
        return names;
    }

    private JsonNode call(String bearer, String tool, Map<String, Object> args) throws Exception {
        return rpc(bearer, "tools/call", Map.of("name", tool, "arguments", args)).get("result");
    }

    @Test
    void onlyApiTokensWithTheMcpPermissionGetIn() throws Exception {
        assertEquals(401, raw(null, "tools/list", null, null).getStatus());
        // A sign-in session is refused
        assertEquals(403, raw(login(user), "tools/list", null, null).getStatus());
        // A token without mcp, even with every scope
        assertEquals(403, raw(token(user, List.of("read", "write"), List.of()), "tools/list", null, null).getStatus());
        String t = token(user, List.of("read"), List.of("mcp"));
        // Browser pages are refused
        assertEquals(403, raw(t, "tools/list", null, "https://evil.example").getStatus());
        JsonNode init = rpc(t, "initialize", Map.of("protocolVersion", "2025-06-18", "capabilities", Map.of(),
                "clientInfo", Map.of("name", "test", "version", "1")));
        assertEquals("CertVault", init.at("/result/serverInfo/name").asString());
        assertTrue(init.at("/result/instructions").asString().contains("Private keys are never sent"));
        assertTrue(init.at("/result/instructions").asString().contains("never install it on your own"));
        // A read-only token can still POST to /mcp: it is not a write by itself
        assertFalse(toolNames(t).isEmpty());
    }

    @Test
    void toolsFollowTheTokenPermissions() throws Exception {
        String readOnly = token(user, List.of("read"), List.of("mcp"));
        List<String> names = toolNames(readOnly);
        assertTrue(names.containsAll(List.of("whoami", "list_ssl_certs", "get_ssl_cert", "list_expiring_certs",
                "list_cas", "get_ca")), names.toString());
        assertFalse(names.contains("issue_ssl_cert"));
        assertFalse(names.contains("create_privkey_link"));
        assertFalse(names.contains("inspect_cert"));
        // A hidden tool cannot be called either
        JsonNode denied = call(readOnly, "issue_ssl_cert", Map.of("caUuid", "x", "commonName", "a", "expiry", 1));
        assertTrue(denied.get("isError").asBoolean());
        assertTrue(denied.at("/content/0/text").asString().contains("ssl:issue"), denied.toString());

        String narrowed = token(user, List.of("read", "write"), List.of("mcp", "ssl:read", "ssl:issue"));
        names = toolNames(narrowed);
        assertTrue(names.contains("issue_ssl_cert"));
        assertFalse(names.contains("renew_ssl_cert"), "write was narrowed to ssl:issue");
        assertFalse(names.contains("list_cas"), "read was narrowed to ssl:read");
        assertFalse(names.contains("create_privkey_link"), "ssl:privkey is never implied");

        String full = token(user, List.of("read", "write"), List.of("mcp", "ssl:privkey"));
        assertTrue(toolNames(full).containsAll(List.of("issue_ssl_cert", "renew_ssl_cert", "update_ssl_comment",
                "create_privkey_link", "inspect_cert", "convert_cert")));

        // Every tool states what it changes
        for ( JsonNode tool : rpc(full, "tools/list", null).at("/result/tools") ) {
            assertNotNull(tool.at("/annotations/readOnlyHint"), tool.toString());
            assertTrue(tool.has("outputSchema"), tool.get("name").asString());
        }
        JsonNode who = call(full, "whoami", Map.of());
        assertEquals(user, who.at("/structuredContent/username").asString());
        assertEquals("USER", who.at("/structuredContent/role").asString());
    }

    @Test
    void issueWithoutPrivateKeysAndRedeemTheLinkOnce() throws Exception {
        String ca = boundCa(user);
        String t = token(user, List.of("read", "write"), List.of("mcp", "ssl:privkey"));
        JsonNode cas = call(t, "list_cas", Map.of());
        assertEquals(ca, cas.at("/structuredContent/items/0/uuid").asString(), cas.toString());

        JsonNode issued = call(t, "issue_ssl_cert", Map.of("caUuid", ca, "commonName", "mcp.example", "expiry", 90,
                "subjectAltNames", List.of(Map.of("type", "DNS_NAME", "value", "mcp.example"))));
        assertFalse(issued.get("isError").asBoolean(), issued.toString());
        JsonNode cert = issued.get("structuredContent");
        String uuid = cert.get("uuid").asString();
        assertEquals("active", cert.get("status").asString());
        assertTrue(cert.get("pem").asString().startsWith("-----BEGIN CERTIFICATE-----"));
        // The subject was completed from the CA
        JsonNode got = call(t, "get_ssl_cert", Map.of("uuid", uuid)).get("structuredContent");
        String subject = got.at("/details/subject").toString();
        assertTrue(subject.contains("\"GD\"") && subject.contains("\"CV\"") && subject.contains("mcp.example"), subject);
        assertTrue(got.at("/details/extensions").toString().contains("mcp.example"), "SAN values are kept");
        assertFalse(got.toString().contains("\"signature\""));
        // No private key anywhere in what the model sees
        assertFalse(issued.toString().contains("PRIVATE KEY"));
        assertFalse(issued.toString().contains("\"privkey\""));
        String url = cert.at("/privateKey/url").asString();
        assertTrue(url.contains("/dashboard/privkey/"), url);
        String ticket = url.substring(url.lastIndexOf('/') + 1);

        // The link is for the person, signed in: not for tokens, not for other users
        assertEquals(403, mvc.perform(get("/api/v1/user/privkey-link/" + ticket).header("Authorization", "Bearer " + t))
                .andReturn().getResponse().getStatus());
        String otherSession = login(other);
        assertEquals(404, rest(get("/api/v1/user/privkey-link/" + ticket), otherSession, null).get("code").asInt());
        assertEquals(404, rest(post("/api/v1/user/privkey-link/" + ticket), otherSession, null).get("code").asInt());

        String session = login(user);
        JsonNode info = rest(get("/api/v1/user/privkey-link/" + ticket), session, null);
        assertEquals(uuid, info.at("/data/certUuid").asString(), info.toString());
        JsonNode key = rest(post("/api/v1/user/privkey-link/" + ticket), session, null);
        assertEquals(200, key.get("code").asInt(), key.toString());
        String pem = new String(Base64.getMimeDecoder().decode(key.at("/data/privkey").asString()));
        assertTrue(pem.contains("PRIVATE KEY"));
        // Once only
        assertEquals(404, rest(post("/api/v1/user/privkey-link/" + ticket), session, null).get("code").asInt());
        assertEquals(404, rest(get("/api/v1/user/privkey-link/" + ticket), session, null).get("code").asInt());

        // An expired link is refused
        String url2 = call(t, "create_privkey_link", Map.of("uuid", uuid)).at("/structuredContent/url").asString();
        String ticket2 = url2.substring(url2.lastIndexOf('/') + 1);
        privkeyTicketMapper.update(null, new UpdateWrapper<PrivkeyTicket>().eq("cert_uuid", uuid).isNull("used_at")
                .set("expires_at", LocalDateTime.now().minusMinutes(1)));
        JsonNode expired = rest(post("/api/v1/user/privkey-link/" + ticket2), session, null);
        assertEquals(404, expired.get("code").asInt());
        assertTrue(expired.get("msg").asString().contains("expired"), expired.toString());

        // Audit: issued through MCP, by which client; the link and the download are recorded
        auditRecorder.flush();
        List<AuditLog> entries = auditLogMapper.selectList(new QueryWrapper<AuditLog>().eq("target_id", uuid)
                .orderByAsc("id"));
        List<String> actions = entries.stream().map(AuditLog::getAction).toList();
        assertTrue(actions.containsAll(List.of("SSL_ISSUE", "SSL_PRIVKEY_LINK", "SSL_PRIVKEY_EXPORT")), actions.toString());
        AuditLog issue = entries.stream().filter(e -> e.getAction().equals("SSL_ISSUE")).findFirst().orElseThrow();
        assertEquals("MCP", issue.getClient());
        assertEquals("claude-code/2.1.0", issue.getClientName());
        assertNotNull(issue.getApiTokenUuid());
        AuditLog export = entries.stream().filter(e -> e.getAction().equals("SSL_PRIVKEY_EXPORT")).findFirst().orElseThrow();
        assertEquals("WEB", export.getClient());
        // Read-only tools are not audited
        assertTrue(auditLogMapper.selectCount(new QueryWrapper<AuditLog>().eq("client", "MCP")
                .eq("actor_username", user).notIn("action", "SSL_ISSUE", "SSL_PRIVKEY_LINK")) == 0);
    }

    @Test
    void renewCommentExpiringAndTools() throws Exception {
        String ca = boundCa(user);
        String t = token(user, List.of("read", "write"), List.of("mcp"));
        JsonNode issued = call(t, "issue_ssl_cert", Map.of("caUuid", ca, "commonName", "soon.example", "expiry", 10));
        String uuid = issued.at("/structuredContent/uuid").asString();
        // Without ssl:privkey the result explains where to get the key
        assertFalse(issued.at("/structuredContent/privateKey").has("url"));
        assertTrue(issued.at("/structuredContent/privateKey/note").asString().contains("web UI"));

        JsonNode expiring = call(t, "list_expiring_certs", Map.of("days", 15)).get("structuredContent");
        assertTrue(expiring.toString().contains(uuid), expiring.toString());
        assertFalse(call(t, "list_expiring_certs", Map.of("days", 5)).get("structuredContent").toString().contains(uuid));

        JsonNode renamed = call(t, "update_ssl_comment", Map.of("uuid", uuid, "comment", "Renamed by MCP"));
        assertEquals("Renamed by MCP", renamed.at("/structuredContent/comment").asString(), renamed.toString());
        JsonNode renewed = call(t, "renew_ssl_cert", Map.of("uuid", uuid, "expiry", 60));
        assertFalse(renewed.get("isError").asBoolean(), renewed.toString());
        assertTrue(renewed.at("/structuredContent/daysLeft").asInt() >= 59);

        // Another user's certificate is not visible
        String ot = token(other, List.of("read", "write"), List.of("mcp"));
        JsonNode foreign = call(ot, "get_ssl_cert", Map.of("uuid", uuid));
        assertTrue(foreign.get("isError").asBoolean());
        assertTrue(foreign.at("/content/0/text").asString().contains("not yours"), foreign.toString());

        // Inspect never reveals key material
        String pem = call(t, "get_ssl_cert", Map.of("uuid", uuid, "includeChain", false)).at("/structuredContent/pem").asString();
        JsonNode inspected = call(t, "inspect_cert", Map.of("pem", pem));
        assertEquals("CERTIFICATE", inspected.at("/structuredContent/type").asString(), inspected.toString());
        String keyPem = "-----BEGIN PRIVATE KEY-----\nMC4CAQAwBQYDK2VwBCIEIEm1pKv7hHS0y9vXvKy0l2Yb3Nq3i0d8hT2wq7vS1Dc4\n-----END PRIVATE KEY-----\n";
        JsonNode key = call(t, "inspect_cert", Map.of("pem", keyPem));
        assertEquals("PRIVATE_KEY", key.at("/structuredContent/type").asString(), key.toString());
        assertFalse(key.at("/structuredContent/privateKey").has("params"), "no private key values");
        assertFalse(key.toString().contains("SbWkq/uEdLTL"), "the key is not echoed");
        JsonNode der = call(t, "convert_cert", Map.of("pem", pem));
        JsonNode back = call(t, "convert_cert", Map.of("der", der.at("/structuredContent/der").asString()));
        assertEquals(pem.strip(), back.at("/structuredContent/pem").asString().strip());
        assertTrue(call(t, "convert_cert", Map.of("pem", "-----BEGIN PRIVATE KEY-----\nAA==\n-----END PRIVATE KEY-----"))
                .get("isError").asBoolean());

        // Invalid arguments are explained
        JsonNode bad = call(t, "list_ssl_certs", Map.of("limit", 500));
        assertTrue(bad.get("isError").asBoolean(), bad.toString());
    }

    @Test
    void issuingIsRateLimited() throws Exception {
        String ca = boundCa(user);
        String t = token(user, List.of("read", "write"), List.of("mcp"));
        for ( int i = 0; i < 3; i++ ) {
            assertFalse(call(t, "issue_ssl_cert", Map.of("caUuid", ca, "commonName", "r" + i + ".example", "expiry", 5))
                    .get("isError").asBoolean());
        }
        JsonNode limited = call(t, "issue_ssl_cert", Map.of("caUuid", ca, "commonName", "r4.example", "expiry", 5));
        assertTrue(limited.get("isError").asBoolean());
        assertTrue(limited.at("/content/0/text").asString().contains("Too many"), limited.toString());
        // Reading is not affected
        assertFalse(call(t, "list_ssl_certs", Map.of()).get("isError").asBoolean());
    }

    @Test
    void requestsAreRateLimitedPerToken() throws Exception {
        String t = token(user, List.of("read"), List.of("mcp"));
        String other = token(user, List.of("read"), List.of("mcp"));
        int before = mcpProperties.getRateLimitPerMinute();
        mcpProperties.setRateLimitPerMinute(2);
        try {
            assertEquals(200, raw(t, "tools/list", null, null).getStatus());
            assertEquals(200, raw(t, "tools/list", null, null).getStatus());
            MockHttpServletResponse limited = raw(t, "tools/list", null, null);
            assertEquals(429, limited.getStatus());
            assertNotNull(limited.getHeader("Retry-After"));
            assertEquals(200, raw(other, "tools/list", null, null).getStatus(), "each token has its own budget");
        } finally {
            mcpProperties.setRateLimitPerMinute(before);
        }
    }

    @Test
    void promptsAreListedAndRendered() throws Exception {
        String t = token(user, List.of("read"), List.of("mcp"));
        List<String> names = new ArrayList<>();
        rpc(t, "prompts/list", null).at("/result/prompts").forEach(p -> names.add(p.get("name").asString()));
        assertEquals(Set.of("expiry_review", "deploy_cert", "diagnose_cert", "issue_wizard"), Set.copyOf(names));
        JsonNode prompt = rpc(t, "prompts/get", Map.of("name", "deploy_cert", "arguments", Map.of("target", "nginx")));
        String text = prompt.at("/result/messages/0/content/text").asString();
        assertTrue(text.contains("nginx") && text.contains("language the user writes in"), text);
        JsonNode missing = rpc(t, "prompts/get", Map.of("name", "deploy_cert", "arguments", Map.of()));
        assertTrue(missing.has("error"), missing.toString());
    }
}
