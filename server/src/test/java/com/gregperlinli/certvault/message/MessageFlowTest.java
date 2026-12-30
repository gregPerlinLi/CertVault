package com.gregperlinli.certvault.message;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.ApiToken;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.domain.entities.UserMessage;
import com.gregperlinli.certvault.mapper.ApiTokenMapper;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.mapper.UserMessageMapper;
import com.gregperlinli.certvault.mcp.McpTestSupport;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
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
 * Who gets which message, and when it is settled
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class MessageFlowTest extends McpTestSupport {

    private static final String INBOX = "/api/v1/user/message";
    private static final String ANNOUNCE = "/api/v1/superadmin/announcement";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    ExpiryReminder expiryReminder;
    @Resource
    MessageStore messageStore;
    @Resource
    CertificateMapper certificateMapper;
    @Resource
    ApiTokenMapper apiTokenMapper;
    @Resource
    UserMessageMapper messageMapper;

    private String superadmin;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        users(userService);
        superadmin = "ps" + UUID.randomUUID().toString().substring(0, 8);
        userService.createUsers(List.of(new CreateUserDTO(superadmin, "P Super", superadmin + "@t.example", PASSWORD,
                AccountTypeConstant.SUPERADMIN.getAccountType())));
    }

    private static int code(JsonNode r) {
        return r.get("code").asInt();
    }

    private static void ok(JsonNode r) {
        assertEquals(200, code(r), r.toString());
    }

    private JsonNode inbox(String account, String query) throws Exception {
        auditRecorder.flush();
        JsonNode r = rest(get(INBOX + "?limit=100" + query), login(account), null);
        ok(r);
        return r.at("/data/list");
    }

    private List<String> kinds(String account, String query) throws Exception {
        List<String> kinds = new ArrayList<>();
        inbox(account, query).forEach(m -> kinds.add(m.get("kind").asString()));
        return kinds;
    }

    private int unread(String account) throws Exception {
        return rest(get(INBOX + "/unread"), login(account), null).get("data").asInt();
    }

    private JsonNode latest(String account) throws Exception {
        return inbox(account, "").get(0);
    }

    private String cert(String ca, String name) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("country", "CN", "province", "GD", "city", "GZ",
                "organization", "CV", "organizationalUnit", "QA", "algorithm", "EC", "keySize", 256, "expiry", 90));
        body.putAll(Map.of("caUuid", ca, "commonName", name, "comment", name));
        JsonNode r = rest(post("/api/v1/user/cert/ssl"), login(user), body);
        ok(r);
        return r.at("/data/uuid").asString();
    }

    @Test
    void caChangesReachThoseWhoUseIt() throws Exception {
        String ca = boundCa(user);
        JsonNode bound = latest(user);
        assertEquals("CA_BOUND", bound.get("kind").asString());
        assertEquals("CA", bound.get("category").asString());
        assertEquals("MCP Issuing", bound.at("/data/name").asString());
        assertEquals(admin, bound.at("/data/by").asString());
        assertEquals(ca, bound.get("refId").asString());
        assertTrue(kinds(admin, "").isEmpty(), "nothing about one's own actions");

        String t = login(admin);
        ok(rest(patch("/api/v1/admin/cert/ca/" + ca + "/available"), t, null));
        assertEquals("CA_DISABLED", latest(user).get("kind").asString());
        ok(rest(patch("/api/v1/admin/cert/ca/" + ca + "/available"), t, null));
        assertEquals("CA_ENABLED", latest(user).get("kind").asString());

        // No binding any more, but still a certificate of that CA
        cert(ca, "left.example");
        ok(rest(post("/api/v1/admin/cert/ca/bind/delete"), t, Map.of("caUuid", ca, "username", user)));
        assertEquals("CA_UNBOUND", latest(user).get("kind").asString());
        ok(rest(post("/api/v1/admin/cert/ca/" + ca + "/revoke"), t, Map.of("reason", 5)));
        assertEquals("CA_REVOKED", latest(user).get("kind").asString());
        assertTrue(kinds(other, "").isEmpty());
        assertTrue(kinds(user, "&category=ACCOUNT").isEmpty());
        assertEquals(5, kinds(user, "&category=CA").size());
    }

    @Test
    void accountChanges() throws Exception {
        ok(rest(patch("/api/v1/user/profile"), login(user), Map.of("oldPassword", PASSWORD, "newPassword", PASSWORD + "x")));
        ok(rest(patch("/api/v1/superadmin/user/" + user), login(superadmin), Map.of("newPassword", PASSWORD)));
        ok(rest(patch("/api/v1/superadmin/user/role"), login(superadmin), Map.of("username", user, "role", 2)));
        // Setting the same role changes nothing
        ok(rest(patch("/api/v1/superadmin/user/role"), login(superadmin), Map.of("username", user, "role", 2)));
        assertEquals(List.of("ROLE_CHANGED", "PASSWORD_RESET", "PASSWORD_CHANGED"), kinds(user, "&category=ACCOUNT"));
        JsonNode all = inbox(user, "");
        assertEquals(1, all.get(0).at("/data/from").asInt());
        assertEquals(2, all.get(0).at("/data/to").asInt());
        assertEquals(superadmin, all.get(1).at("/data/by").asString());
        assertTrue(all.get(1).at("/data/ip").isMissingNode(), "not the address of the superadmin");
        assertFalse(all.get(2).at("/data/ip").isMissingNode());
        assertFalse(all.toString().contains(PASSWORD));

        // A refused change is no change
        assertNotEquals(200, code(rest(patch("/api/v1/user/profile"), login(user), Map.of("oldPassword", "no", "newPassword", "x"))));
        assertEquals(3, kinds(user, "").size());
    }

    @Test
    void remindersComeOncePerStepAndSettleOnRenewal() throws Exception {
        String ca = boundCa(user);
        String c = cert(ca, "soon.example");
        String expiring = "&category=EXPIRY";
        expiryReminder.remind();
        assertTrue(kinds(user, expiring).isEmpty(), "90 days left");

        expiresIn(c, 20);
        expiryReminder.remind();
        expiryReminder.remind();
        assertEquals(1, kinds(user, expiring).size(), "once");
        assertEquals(30, latest(user).at("/data/step").asInt());
        messageMapper.update(null, new UpdateWrapper<UserMessage>().eq("ref_id", c).set("created_at", LocalDateTime.now().minusHours(1)));
        expiresIn(c, 5);
        expiryReminder.remind();
        assertEquals(7, latest(user).at("/data/step").asInt());
        ok(rest(put("/api/v1/user/cert/ssl/" + c), login(user), Map.of("expiry", 90)));
        assertTrue(kinds(user, expiring + "&unread=true").isEmpty(), "settled by the renewal");
        assertEquals(2, kinds(user, expiring).size());

        String token = token(other, List.of("read"), List.of());
        assertFalse(token.isBlank());
        ApiToken row = apiTokenMapper.selectOne(new QueryWrapper<ApiToken>().orderByDesc("id").last("LIMIT 1"));
        apiTokenMapper.update(null, new UpdateWrapper<ApiToken>().eq("id", row.getId())
                .set("created_at", LocalDateTime.now().minusDays(60)).set("expires_at", LocalDateTime.now().plusDays(3)));
        expiryReminder.remind();
        assertEquals(List.of("TOKEN_EXPIRING"), kinds(other, ""));

        // Revoked ones are not mentioned
        String revoked = cert(ca, "gone.example");
        expiresIn(revoked, 5);
        ok(rest(post("/api/v1/user/cert/ssl/" + revoked + "/revoke"), login(user), Map.of("reason", 5)));
        expiryReminder.remind();
        assertTrue(inbox(user, expiring).valueStream().noneMatch(m -> m.get("refId").asString().equals(revoked)));
    }

    private void expiresIn(String cert, int days) {
        certificateMapper.update(null, new UpdateWrapper<Certificate>().eq("uuid", cert)
                .set("not_before", LocalDateTime.now().minusDays(70)).set("not_after", LocalDateTime.now().plusDays(days)));
    }

    @Test
    void shortCertificatesAreNotAnnouncedWhenIssued() {
        LocalDateTime now = LocalDateTime.now();
        assertNull(ExpiryReminder.step(now, now.plusDays(7), ExpiryReminder.CERT_STEPS, now));
        assertNull(ExpiryReminder.step(now, now.plusDays(31), ExpiryReminder.CERT_STEPS, now.plusDays(1)));
        assertEquals(1, ExpiryReminder.step(now, now.plusDays(7), ExpiryReminder.CERT_STEPS, now.plusDays(6)));
        assertEquals(0, ExpiryReminder.step(now, now.plusDays(1), ExpiryReminder.CERT_STEPS, now.plusDays(1)));
        assertNull(ExpiryReminder.step(now, now.plusDays(90), ExpiryReminder.CERT_STEPS, now.plusDays(50)));
    }

    @Test
    void crossSigningRequests() throws Exception {
        String second = "pb" + UUID.randomUUID().toString().substring(0, 8);
        userService.createUsers(List.of(new CreateUserDTO(second, "P Second", second + "@t.example", PASSWORD,
                AccountTypeConstant.ADMIN.getAccountType())));
        String mine = root(admin, "Inbox A"), theirs = root(second, "Inbox B");
        JsonNode asked = rest(post("/api/v1/admin/cert/cross/request"), login(admin),
                Map.of("subjectUuid", mine, "issuerUuid", theirs, "expiry", 365, "note", "please"));
        ok(asked);
        String uuid = asked.at("/data/uuid").asString();

        JsonNode m = latest(second);
        assertEquals("CROSS_REQUEST", m.get("kind").asString());
        assertEquals("PENDING", m.get("status").asString());
        assertEquals("Inbox A", m.at("/data/subject").asString());
        assertEquals("please", m.at("/data/note").asString());
        assertTrue(kinds(admin, "").isEmpty());
        assertEquals(1, unread(second));

        ok(rest(post("/api/v1/admin/cert/cross/request/" + uuid + "/decision"), login(second), Map.of("approve", true)));
        assertTrue(latest(second).get("read").asBoolean(), "answered");
        assertEquals("CROSS_APPROVED", latest(admin).get("kind").asString());
        assertEquals(1, unread(admin));
        ok(rest(post("/api/v1/admin/cert/cross/request/" + uuid + "/decision"), login(second), Map.of("approve", false)));
        JsonNode withdrawn = latest(admin);
        assertEquals("CROSS_REJECTED", withdrawn.get("kind").asString());
        assertTrue(withdrawn.at("/data/withdrawn").asBoolean());
        assertEquals("REJECTED", withdrawn.get("status").asString());
        assertEquals(1, unread(admin), "the approval is settled");
    }

    private String root(String owner, String name) throws Exception {
        JsonNode r = rest(post("/api/v1/admin/cert/ca"), login(owner), Map.of("country", "CN", "province", "GD",
                "city", "GZ", "organization", "CV", "organizationalUnit", "QA", "algorithm", "EC", "keySize", 384,
                "commonName", name, "expiry", 3650, "comment", name));
        ok(r);
        return r.at("/data/uuid").asString();
    }

    @Test
    void announcementsAndTheInboxItself() throws Exception {
        String sa = login(superadmin);
        assertEquals(403, code(rest(post(ANNOUNCE), login(admin), Map.of("title", "no"))));
        assertEquals(422, code(rest(post(ANNOUNCE), sa, Map.of("title", " "))));
        assertEquals(422, code(rest(post(ANNOUNCE), sa, Map.of("title", "x".repeat(101)))));
        JsonNode sent = rest(post(ANNOUNCE), sa, Map.of("title", "Maintenance", "body", "Tonight\n<b>22:00</b>"));
        ok(sent);
        String id = sent.get("data").asString();
        assertEquals("Tonight\n<b>22:00</b>", latest(user).at("/data/body").asString());
        assertEquals(1, unread(user));
        assertEquals(0, unread(superadmin), "the sender knows it");

        // Only one's own messages, only signed in
        String mine = latest(user).get("uuid").asString();
        ok(rest(post(INBOX + "/read"), login(other), Map.of("uuids", List.of(mine))));
        ok(rest(delete(INBOX + "/" + mine), login(other), null));
        assertEquals(1, unread(user));
        String token = token(user, List.of("read", "write"), List.of());
        assertEquals(403, code(rest(get(INBOX), token, null)));
        assertEquals(403, code(rest(post(ANNOUNCE), token(superadmin, List.of("read", "write", "admin"), List.of()), Map.of("title", "x"))));

        assertEquals(1, rest(post(INBOX + "/read"), login(user), Map.of("uuids", List.of())).get("data").asInt());
        assertEquals(0, rest(post(INBOX + "/read"), login(user), Map.of()).get("data").asInt());
        ok(rest(delete(INBOX + "/" + mine), login(user), null));
        assertTrue(kinds(user, "").isEmpty());

        assertEquals(1, kinds(other, "").size());
        ok(rest(delete(ANNOUNCE + "/" + id), sa, null));
        assertTrue(kinds(other, "").isEmpty());
        assertEquals(404, code(rest(delete(ANNOUNCE + "/" + id), sa, null)));

        ok(rest(post(ANNOUNCE), sa, Map.of("title", "Old")));
        messageMapper.update(null, new UpdateWrapper<UserMessage>().eq("uuid", latest(user).get("uuid").asString())
                .set("created_at", LocalDateTime.now().minusDays(MessageStore.KEEP_DAYS + 1)));
        messageStore.cleanup();
        assertTrue(kinds(user, "").isEmpty());
    }
}
