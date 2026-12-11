package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditRetentionJob;
import com.gregperlinli.certvault.audit.AuditStore;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Audit log integration tests
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class AuditControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String PASSWORD = "Passw0rd!";

    @Resource
    WebApplicationContext context;

    @Resource
    IUserService userService;

    @Resource
    AuditRecorder auditRecorder;

    @Resource
    AuditStore auditStore;

    @Resource
    AuditLogMapper auditLogMapper;

    @Resource
    AuditRetentionJob auditRetentionJob;

    private MockMvc mvc;

    private String user;

    private String admin;

    private String superadmin;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        user = "au" + suffix;
        admin = "aa" + suffix;
        superadmin = "as" + suffix;
        userService.createUsers(List.of(
                new CreateUserDTO(user, "Audit User", user + "@test.example", PASSWORD, AccountTypeConstant.USER.getAccountType()),
                new CreateUserDTO(admin, "Audit Admin", admin + "@test.example", PASSWORD, AccountTypeConstant.ADMIN.getAccountType()),
                new CreateUserDTO(superadmin, "Audit Superadmin", superadmin + "@test.example", PASSWORD, AccountTypeConstant.SUPERADMIN.getAccountType())
        ));
    }

    private MockHttpServletResponse login(String account, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) Firefox/140.0")
                        .with(r -> { r.setRemoteAddr("203.0.113.7"); return r; })
                        .content(MAPPER.writeValueAsString(Map.of("username", account, "password", password))))
                .andReturn().getResponse();
    }

    private String token(String account) throws Exception {
        return json(login(account, PASSWORD)).at("/data/accessToken").asString();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        req.header("Authorization", "Bearer " + token);
        if ( body != null ) {
            req.contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body));
        }
        return json(mvc.perform(req).andReturn().getResponse());
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsString());
    }

    private List<AuditLog> entries(String action, String actorUsername) {
        auditRecorder.flush();
        return auditLogMapper.selectList(new QueryWrapper<AuditLog>()
                .eq("action", action).eq("actor_username", actorUsername).orderByAsc("id"));
    }

    private String rootCa(String adminToken) throws Exception {
        JsonNode ca = call(post("/api/v1/admin/cert/ca"), adminToken, Map.of(
                "algorithm", "RSA", "keySize", 2048, "commonName", "Audit Root", "country", "CN",
                "province", "GD", "city", "GZ", "organization", "CV", "organizationalUnit", "QA",
                "expiry", 365, "comment", "Audit Root CA"));
        assertEquals(200, ca.get("code").asInt(), ca.toString());
        return ca.at("/data/uuid").asString();
    }

    @Test
    void loginSuccessAndMergedFailures() throws Exception {
        assertEquals(200, json(login(user, PASSWORD)).get("code").asInt());
        List<AuditLog> logins = entries("LOGIN", user);
        assertEquals(1, logins.size());
        AuditLog login = logins.getFirst();
        assertTrue(login.getSuccess());
        assertEquals("203.0.113.7", login.getIp());
        assertEquals("WEB", login.getClient());
        assertEquals("NORMAL", login.getRisk());
        assertNotNull(login.getSessionId());
        assertTrue(login.getDetail().contains("password"));

        for ( int i = 0; i < 3; i++ ) {
            assertEquals(444, json(login(user, "wrong")).get("code").asInt());
        }
        List<AuditLog> failures = entries("LOGIN_FAILED", user);
        assertEquals(1, failures.size(), "failures within the window are merged");
        AuditLog failure = failures.getFirst();
        assertFalse(failure.getSuccess());
        assertNull(failure.getActorUid());
        assertNotNull(failure.getSubjectUid(), "the account owner is the subject");
        assertEquals(3, MAPPER.readTree(failure.getDetail()).get("count").asInt());
        assertFalse(failure.getDetail().contains("wrong"), "passwords are never stored");

        // Unknown account: no subject, attempted name kept
        String ghost = "ghost" + UUID.randomUUID().toString().substring(0, 6);
        login(ghost, "x");
        AuditLog unknown = entries("LOGIN_FAILED", ghost).getFirst();
        assertNull(unknown.getSubjectUid());
    }

    @Test
    void issuanceAndPrivkeyExport() throws Exception {
        String adminToken = token(admin);
        String caUuid = rootCa(adminToken);
        assertEquals(200, call(post("/api/v1/admin/cert/ca/bind/create"), adminToken,
                Map.of("caUuid", caUuid, "username", user)).get("code").asInt());

        String userToken = token(user);
        JsonNode cert = call(post("/api/v1/user/cert/ssl"), userToken, Map.ofEntries(
                Map.entry("caUuid", caUuid), Map.entry("algorithm", "RSA"), Map.entry("keySize", 2048),
                Map.entry("commonName", "audit.example"), Map.entry("country", "CN"), Map.entry("province", "GD"),
                Map.entry("city", "GZ"), Map.entry("organization", "CV"), Map.entry("organizationalUnit", "QA"),
                Map.entry("expiry", 30), Map.entry("comment", "Audit cert"),
                Map.entry("subjectAltNames", List.of(Map.of("type", "DNS_NAME", "value", "audit.example")))));
        assertEquals(200, cert.get("code").asInt(), cert.toString());
        String certUuid = cert.at("/data/uuid").asString();

        AuditLog issue = entries("SSL_ISSUE", user).getFirst();
        assertEquals(certUuid, issue.getTargetId());
        assertEquals("Audit cert", issue.getTargetName());
        assertTrue(issue.getDetail().contains(caUuid));

        AuditLog create = entries("CA_CREATE", admin).getFirst();
        assertEquals(caUuid, create.getTargetId());
        AuditLog bind = entries("CA_BIND", admin).getFirst();
        assertNotNull(bind.getSubjectUid());

        // Wrong password: recorded as a failure
        JsonNode denied = call(post("/api/v1/user/cert/ssl/" + certUuid + "/privkey"), userToken, Map.of("password", "nope"));
        assertEquals(403, denied.get("code").asInt());
        JsonNode exported = call(post("/api/v1/user/cert/ssl/" + certUuid + "/privkey"), userToken, Map.of("password", PASSWORD));
        assertEquals(200, exported.get("code").asInt());
        String privkey = exported.get("data").asString();

        List<AuditLog> exports = entries("SSL_PRIVKEY_EXPORT", user);
        assertEquals(2, exports.size());
        assertFalse(exports.get(0).getSuccess());
        assertTrue(exports.get(1).getSuccess());
        assertEquals("HIGH", exports.get(1).getRisk());
        auditLogMapper.selectList(new QueryWrapper<AuditLog>().eq("actor_username", user)).forEach(e -> {
            assertFalse(String.valueOf(e.getDetail()).contains(PASSWORD));
            assertFalse(String.valueOf(e.getDetail()).contains(privkey.substring(0, 40)));
        });

        // Export is refused when it cannot be audited
        Object mapper = ReflectionTestUtils.getField(auditStore, "auditLogMapper");
        AuditLogMapper broken = Mockito.mock(AuditLogMapper.class);
        Mockito.when(broken.insert(Mockito.any(AuditLog.class))).thenThrow(new RuntimeException("disk full"));
        ReflectionTestUtils.setField(auditStore, "auditLogMapper", broken);
        try {
            JsonNode refused = call(post("/api/v1/user/cert/ssl/" + certUuid + "/privkey"), userToken, Map.of("password", PASSWORD));
            assertEquals(500, refused.get("code").asInt());
            assertTrue(refused.get("data").isNull(), "no key is returned");
            // Other operations still work
            assertEquals(200, call(patch("/api/v1/user/cert/ssl/" + certUuid + "/comment"), userToken,
                    Map.of("comment", "renamed")).get("code").asInt());
            auditRecorder.flush();
        } finally {
            ReflectionTestUtils.setField(auditStore, "auditLogMapper", mapper);
        }
    }

    @Test
    void auditLogRequiresSuperadmin() throws Exception {
        String adminToken = token(admin);
        assertEquals(403, mvc.perform(get("/api/v1/superadmin/audit").header("Authorization", "Bearer " + adminToken))
                .andReturn().getResponse().getStatus());
        assertEquals(403, mvc.perform(get("/api/v1/superadmin/audit/export").header("Authorization", "Bearer " + adminToken))
                .andReturn().getResponse().getStatus());

        String superToken = token(superadmin);
        auditRecorder.flush();
        JsonNode list = call(get("/api/v1/superadmin/audit").param("actor", superadmin).param("action", "LOGIN"), superToken, null);
        assertEquals(200, list.get("code").asInt());
        assertEquals(1, list.at("/data/total").asInt());
        assertEquals("203.0.113.7", list.at("/data/list/0/ip").asString());
    }

    @Test
    void userViewIsScoped() throws Exception {
        String adminToken = token(admin);
        String caUuid = rootCa(adminToken);
        call(post("/api/v1/admin/cert/ca/bind/create"), adminToken, Map.of("caUuid", caUuid, "username", user));
        login(user, "wrong");
        String userToken = token(user);
        auditRecorder.flush();

        JsonNode view = call(get("/api/v1/user/audit").param("limit", "50"), userToken, null);
        assertEquals(200, view.get("code").asInt());
        boolean sawBind = false, sawFailure = false, sawOwnLogin = false;
        for ( JsonNode e : view.at("/data/list") ) {
            switch ( e.get("action").asString() ) {
                case "CA_BIND" -> {
                    sawBind = true;
                    assertFalse(e.get("self").asBoolean());
                    assertFalse(e.has("actor"), "other actors are hidden");
                    assertFalse(e.has("ip"));
                    assertFalse(e.has("userAgent"));
                    assertEquals(2, e.get("actorRole").asInt());
                }
                case "LOGIN_FAILED" -> {
                    sawFailure = true;
                    assertEquals("203.0.113.7", e.get("ip").asString());
                    assertFalse(e.has("actor"));
                }
                case "LOGIN" -> {
                    sawOwnLogin = true;
                    assertTrue(e.get("self").asBoolean());
                    assertEquals(user, e.get("actor").asString());
                    assertTrue(e.has("userAgent"));
                }
                case "CA_CREATE" -> fail("the admin's CA creation is not related to the user");
                default -> {
                }
            }
        }
        assertTrue(sawBind && sawFailure && sawOwnLogin, view.toString());
    }

    @Test
    void exportIsAudited() throws Exception {
        String superToken = token(superadmin);
        auditRecorder.flush();
        MockHttpServletResponse csv = mvc.perform(get("/api/v1/superadmin/audit/export")
                        .param("format", "csv").param("actor", superadmin)
                        .header("Authorization", "Bearer " + superToken))
                .andReturn().getResponse();
        assertEquals(200, csv.getStatus());
        String body = csv.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(body.contains("time,uuid,category,action"));
        assertTrue(body.contains(",LOGIN,"));

        MockHttpServletResponse jsonExport = mvc.perform(get("/api/v1/superadmin/audit/export")
                        .param("format", "json").param("actor", superadmin)
                        .header("Authorization", "Bearer " + superToken))
                .andReturn().getResponse();
        JsonNode rows = MAPPER.readTree(jsonExport.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(rows.isArray() && rows.size() >= 2, "login and the first export");

        List<AuditLog> exports = entries("AUDIT_EXPORT", superadmin);
        assertEquals(2, exports.size());
        assertEquals("HIGH", exports.getFirst().getRisk());
        assertTrue(exports.getFirst().getDetail().contains(superadmin));
    }

    @Test
    void retentionPurgesOldEntries() {
        AuditLog old = new AuditLog();
        old.setUuid(UUID.randomUUID().toString());
        old.setCreatedAt(LocalDateTime.now().minusDays(400));
        old.setCategory("AUTH");
        old.setAction("LOGIN");
        old.setRisk("NORMAL");
        old.setSuccess(true);
        auditLogMapper.insert(old);
        assertTrue(auditRetentionJob.purge() >= 1);
        assertNull(auditLogMapper.selectOne(new QueryWrapper<AuditLog>().eq("uuid", old.getUuid())));
    }
}
