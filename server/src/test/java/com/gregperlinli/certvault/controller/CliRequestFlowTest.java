package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.CliRequest;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.mapper.CliRequestMapper;
import com.gregperlinli.certvault.mcp.McpTestSupport;
import com.gregperlinli.certvault.service.CliRequestService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.hpke.HPKE;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Private keys for the CLI: approved in the web UI, or unattended with a token made for it
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class CliRequestFlowTest extends McpTestSupport {

    private static final String CLI = "/api/v1/user/cli/privkey-request";
    private static final String WEB = "/api/v1/user/cli-request";
    private static final List<String> RW = List.of("read", "write");

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    CliRequestMapper cliRequestMapper;
    @Resource
    CliRequestService cliRequestService;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditLogMapper auditLogMapper;

    private final HPKE hpke = new HPKE(HPKE.mode_base, HPKE.kem_X25519_SHA256, HPKE.kdf_HKDF_SHA256, HPKE.aead_CHACHA20_POLY1305);
    private AsymmetricCipherKeyPair pair;
    private String ca;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        users(userService);
        pair = hpke.generatePrivateKey();
        ca = boundCa(user);
    }

    private String cert(String name) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("country", "CN", "province", "GD", "city", "GZ",
                "organization", "CV", "organizationalUnit", "QA", "algorithm", "EC", "keySize", 256, "expiry", 90));
        body.putAll(Map.of("caUuid", ca, "commonName", name, "comment", name));
        JsonNode r = rest(post("/api/v1/user/cert/ssl"), login(user), body);
        assertEquals(200, r.get("code").asInt(), r.toString());
        return r.at("/data/uuid").asString();
    }

    private JsonNode ask(String token, List<String> certs) throws Exception {
        return rest(post(CLI), token, Map.of("certUuids", certs, "hostName", "build\u202E-01\n", "clientVersion", "4.0.0",
                "publicKey", Base64.getEncoder().encodeToString(hpke.serializePublicKey(pair.getPublic()))));
    }

    private JsonNode decide(String session, String uuid, boolean approve, String password) throws Exception {
        return rest(post(WEB + "/" + uuid + "/decision"), session, Map.of("approve", approve, "password", password));
    }

    private static int code(JsonNode r) {
        return r.get("code").asInt();
    }

    @Test
    void approvedKeysAreCollectedOnceByTheOneWhoAsked() throws Exception {
        String a = cert("a.example"), b = cert("b.example");
        String token = token(user, RW, List.of("ssl:privkey"));
        JsonNode asked = ask(token, List.of(a, b));
        assertEquals(200, code(asked), asked.toString());
        String uuid = asked.at("/data/uuid").asString();
        assertEquals("PENDING", asked.at("/data/status").asString());
        assertTrue(asked.at("/data/url").asString().endsWith("/dashboard/cli-requests?request=" + uuid));
        assertEquals(403, code(rest(post(CLI + "/" + uuid + "/collect"), token, null)), "not approved yet");

        // The user sees the same code; what the client says is cleaned
        String session = login(user);
        assertEquals(1, rest(get(WEB + "/count"), session, null).get("data").asInt());
        JsonNode seen = rest(get(WEB + "/" + uuid), session, null).get("data");
        assertEquals(asked.at("/data/code").asString(), seen.get("code").asString());
        assertEquals("build-01", seen.get("hostName").asString());
        assertEquals("a.example", seen.at("/certificates/0/comment").asString());
        assertEquals("TOKEN", seen.get("signIn").asString());
        String inbox = "/api/v1/user/message?category=REQUEST";
        JsonNode message = rest(get(inbox), session, null).at("/data/list/0");
        assertEquals("CLI_REQUEST", message.get("kind").asString());
        assertEquals("PENDING", message.get("status").asString());
        assertEquals("b.example", message.at("/data/names/1").asString());
        assertFalse(message.get("read").asBoolean());

        // Only this user, signed in, with the password
        assertEquals(403, code(decide(token, uuid, true, PASSWORD)), "not the token itself");
        assertEquals(404, code(decide(login(other), uuid, true, PASSWORD)));
        assertEquals(404, code(decide(login(admin), uuid, true, PASSWORD)));
        assertEquals(403, code(decide(session, uuid, true, "wrong")));
        assertEquals("PENDING", rest(get(CLI + "/" + uuid), token, null).at("/data/status").asString());
        assertEquals("APPROVED", decide(session, uuid, true, PASSWORD).at("/data/status").asString());
        assertEquals(422, code(decide(session, uuid, false, "")), "already answered");
        message = rest(get(inbox), session, null).at("/data/list/0");
        assertEquals("APPROVED", message.get("status").asString());
        assertTrue(message.get("read").asBoolean());

        // Another token of the same user gets nothing
        String second = token(user, RW, List.of("ssl:privkey"));
        assertEquals(404, code(rest(post(CLI + "/" + uuid + "/collect"), second, null)));
        JsonNode keys = rest(post(CLI + "/" + uuid + "/collect"), token, null);
        assertEquals(200, code(keys), keys.toString());
        assertEquals(2, keys.get("data").size());
        assertFalse(keys.toString().contains("PRIVATE KEY"));
        for ( JsonNode k : keys.get("data") ) {
            byte[] pem = hpke.setupBaseR(Base64.getDecoder().decode(k.get("enc").asString()), pair,
                    "certvault cli privkey v1".getBytes()).open(
                    (uuid + "/" + k.get("certUuid").asString()).getBytes(), Base64.getDecoder().decode(k.get("ciphertext").asString()));
            assertTrue(new String(pem, StandardCharsets.UTF_8).contains("PRIVATE KEY"));
        }
        assertEquals(403, code(rest(post(CLI + "/" + uuid + "/collect"), token, null)), "once only");
        assertEquals("COLLECTED", rest(get(WEB), session, null).at("/data/list/0/status").asString());

        auditRecorder.flush();
        List<AuditLog> log = auditLogMapper.selectList(new QueryWrapper<AuditLog>().eq("target_id", a).orderByAsc("id"));
        List<String> actions = log.stream().map(AuditLog::getAction).toList();
        assertTrue(actions.containsAll(List.of("SSL_PRIVKEY_REQUEST", "SSL_PRIVKEY_APPROVE", "SSL_PRIVKEY_EXPORT")), actions.toString());
        assertTrue(log.stream().anyMatch(e -> e.getAction().equals("SSL_PRIVKEY_APPROVE") && !e.getSuccess()), "wrong password");
    }

    @Test
    void refusedRequests() throws Exception {
        String c = cert("c.example");
        assertEquals(403, code(ask(token(user, RW, List.of()), List.of(c))), "needs ssl:privkey");
        assertEquals(403, code(ask(login(user), List.of(c))), "a browser session cannot ask itself");
        String token = token(user, RW, List.of("ssl:privkey"));
        assertEquals(422, code(ask(token, List.of())));
        assertEquals(422, code(ask(token, java.util.stream.IntStream.range(0, 21).mapToObj(i -> "c" + i).toList())));
        assertEquals(422, code(rest(post(CLI), token, Map.of("certUuids", List.of(c), "publicKey", "AAAA"))));
        assertNotEquals(200, code(ask(token(other, RW, List.of("ssl:privkey")), List.of(c))), "not their certificate");

        String session = login(user);
        String rejected = ask(token, List.of(c)).at("/data/uuid").asString();
        assertEquals("REJECTED", decide(session, rejected, false, "").at("/data/status").asString());
        assertEquals(403, code(rest(post(CLI + "/" + rejected + "/collect"), token, null)));

        String cancelled = ask(token, List.of(c)).at("/data/uuid").asString();
        assertEquals("CANCELLED", rest(delete(CLI + "/" + cancelled), token, null).at("/data/status").asString());
        assertEquals(422, code(decide(session, cancelled, true, PASSWORD)));

        String expired = ask(token, List.of(c)).at("/data/uuid").asString();
        cliRequestMapper.update(null, new UpdateWrapper<CliRequest>().eq("uuid", expired)
                .set("expires_at", LocalDateTime.now().minusSeconds(1)));
        assertEquals("EXPIRED", rest(get(CLI + "/" + expired), token, null).at("/data/status").asString());
        assertEquals(422, code(decide(session, expired, true, PASSWORD)));
        assertEquals(0, rest(get(WEB + "/count"), session, null).get("data").asInt());
        assertEquals(3, rest(get(WEB), session, null).at("/data/total").asInt());

        cliRequestMapper.update(null, new UpdateWrapper<CliRequest>().eq("uuid", expired)
                .set("created_at", LocalDateTime.now().minusDays(31)));
        cliRequestService.cleanup();
        assertEquals(404, code(rest(get(WEB + "/" + expired), session, null)));
    }

    private JsonNode newToken(String session, Map<String, Object> more) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("name", "ci", "scopes", RW,
                "permissions", List.of("ssl:read", "ssl:privkey:unattended")));
        body.putAll(more);
        return rest(post("/api/v1/user/token"), session, body);
    }

    @Test
    void unattendedTokensAreLimited() throws Exception {
        String c = cert("ci.example");
        String session = login(user);
        assertEquals(403, code(newToken(session, Map.of("expiresInDays", 90))), "needs the password");
        assertEquals(403, code(newToken(session, Map.of("expiresInDays", 90, "password", "wrong"))));
        assertEquals(422, code(newToken(session, Map.of("password", PASSWORD))), "must expire");
        assertEquals(422, code(newToken(session, Map.of("password", PASSWORD, "expiresInDays", 400))));
        JsonNode created = newToken(session, Map.of("password", PASSWORD, "expiresInDays", 365));
        assertEquals(200, code(created), created.toString());
        String token = created.at("/data/token").asString(), id = created.at("/data/info/uuid").asString();

        String path = "/api/v1/user/cert/ssl/" + c + "/privkey/unattended";
        JsonNode key = rest(post(path), token, null);
        assertEquals(200, code(key), key.toString());
        assertTrue(new String(Base64.getMimeDecoder().decode(key.get("data").asString())).contains("PRIVATE KEY"));
        // Not through a browser session, nor with the ordinary permission
        assertEquals(403, code(rest(post(path), session, null)));
        assertEquals(403, code(rest(post(path), token(user, RW, List.of("ssl:privkey")), null)));
        assertEquals(403, code(rest(post("/api/v1/user/cert/ssl/" + c + "/privkey"), token, Map.of("password", PASSWORD))));

        // Only their own certificates, even for the admin of the CA
        JsonNode admins = newToken(login(admin), Map.of("password", PASSWORD, "expiresInDays", 30));
        assertEquals(403, code(rest(post(path), admins.at("/data/token").asString(), null)));

        // Changes that make it live longer or give it out again need the password too
        String t = "/api/v1/user/token/" + id;
        assertEquals(200, code(rest(patch(t), session, Map.of("name", "renamed"))));
        assertEquals(403, code(rest(patch(t), session, Map.of("expiresInDays", 300))));
        assertEquals(422, code(rest(patch(t), session, Map.of("expiresInDays", 0, "password", PASSWORD))));
        assertEquals(403, code(rest(post(t + "/rotate"), session, Map.of())));
        assertEquals(422, code(rest(post(t + "/rotate"), session, Map.of("password", PASSWORD, "expiresInDays", 0))));
        assertEquals(200, code(rest(post(t + "/rotate"), session, Map.of("password", PASSWORD))));
        JsonNode plain = rest(post("/api/v1/user/token"), session, Map.of("name", "p", "scopes", RW));
        String p = "/api/v1/user/token/" + plain.at("/data/info/uuid").asString();
        assertEquals(403, code(rest(patch(p), session, Map.of("permissions", List.of("ssl:privkey:unattended"), "expiresInDays", 30))));
        assertEquals(422, code(rest(patch(p), session, Map.of("permissions", List.of("ssl:privkey:unattended"), "password", PASSWORD))));
        assertEquals(200, code(rest(patch(p), session, Map.of("permissions", List.of("ssl:privkey:unattended"),
                "expiresInDays", 30, "password", PASSWORD))));

        auditRecorder.flush();
        assertTrue(auditLogMapper.selectList(new QueryWrapper<AuditLog>().eq("target_id", c).eq("action", "SSL_PRIVKEY_EXPORT")
                .eq("success", true)).stream().anyMatch(e -> e.getDetail().contains("unattended")));
    }
}
