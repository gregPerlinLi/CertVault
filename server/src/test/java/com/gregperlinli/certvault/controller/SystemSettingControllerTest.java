package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.certificate.PkiExtensions;
import com.gregperlinli.certvault.config.properties.AuthProperties;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.SystemSetting;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.mapper.SystemSettingMapper;
import com.gregperlinli.certvault.service.SystemSettingService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Settings changed in the web UI: who may, what is refused, and that they apply at once and on every replica
 *
 * @author gregPerlinLi
 */
@SpringBootTest(properties = "auth.passkey.origins=https://cv.test")
@ActiveProfiles("ci")
class SystemSettingControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Passw0rd!";
    private static final String URI = "/api/v1/superadmin/settings";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    SystemSettingService settings;
    @Resource
    SystemSettingMapper systemSettingMapper;
    @Resource
    AuthProperties authProperties;
    @Resource
    PkiExtensions pkiExtensions;
    @Resource
    AuditLogMapper auditLogMapper;
    @Resource
    AuditRecorder auditRecorder;

    private MockMvc mvc;
    private String username;
    private String token;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        username = newUser(AccountTypeConstant.SUPERADMIN);
        token = signIn(username);
    }

    @AfterEach
    void reset() {
        systemSettingMapper.delete(null);
        settings.refresh();
    }

    private String newUser(AccountTypeConstant role) throws Exception {
        String name = "s" + UUID.randomUUID().toString().substring(0, 8);
        userService.createUsers(List.of(new CreateUserDTO(name, "Test User", name + "@test.example", PASSWORD, role.getAccountType())));
        return name;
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

    private String signIn(String user) throws Exception {
        return call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("username", user, "password", PASSWORD))
                .at("/data/accessToken").asString();
    }

    private JsonNode change(String key, String value) throws Exception {
        Map<String, String> values = new HashMap<>();
        values.put(key, value);
        return call(HttpMethod.PATCH, URI, token, Map.of("values", values, "password", PASSWORD));
    }

    private static int code(JsonNode r) {
        return r.get("code").asInt();
    }

    private JsonNode setting(String key) throws Exception {
        for ( JsonNode s : call(HttpMethod.GET, URI, token, null).get("data") ) {
            if ( key.equals(s.get("key").asString()) ) {
                return s;
            }
        }
        throw new AssertionError(key);
    }

    @Test
    void onlySuperadminsWithConfirmation() throws Exception {
        String admin = signIn(newUser(AccountTypeConstant.ADMIN));
        assertEquals(403, code(call(HttpMethod.GET, URI, admin, null)));
        assertEquals(401, code(call(HttpMethod.GET, URI, null, null)));
        String api = call(HttpMethod.POST, "/api/v1/user/token", token,
                Map.of("name", "t", "scopes", List.of("read", "write", "admin"))).at("/data/token").asString();
        assertEquals(403, code(call(HttpMethod.GET, URI, api, null)));
        Map<String, Object> body = Map.of("values", Map.of("audit.stdout", "false"));
        assertEquals(403, code(call(HttpMethod.PATCH, URI, token, body)));
        assertFalse(setting("audit.stdout").get("overridden").asBoolean());
    }

    @Test
    void appliesAtOnceAndCanBeReset() throws Exception {
        JsonNode before = setting("auth.jwt.access-token-ttl");
        assertEquals("15m", before.get("value").asString());
        JsonNode changed = change("auth.jwt.access-token-ttl", "3600s");
        assertEquals(200, code(changed), changed.toString());
        assertEquals("1h", changed.at("/data/0/to").asString());
        assertEquals(Duration.ofHours(1), authProperties.getJwt().getAccessTokenTtl());
        assertEquals(3600, call(HttpMethod.POST, "/api/v1/auth/login", null,
                Map.of("username", username, "password", PASSWORD)).at("/data/expiresIn").asInt());
        JsonNode after = setting("auth.jwt.access-token-ttl");
        assertTrue(after.get("overridden").asBoolean());
        assertEquals("15m", after.get("defaultValue").asString());
        assertEquals(username, after.get("updatedBy").asString());

        auditRecorder.flush();
        List<AuditLog> entries = auditLogMapper.selectList(new QueryWrapper<AuditLog>().eq("action", "SETTINGS_UPDATE")
                .eq("actor_username", username));
        assertEquals(1, entries.size());
        assertTrue(entries.getFirst().getDetail().contains("15m") && entries.getFirst().getDetail().contains("1h"),
                entries.getFirst().getDetail());
        assertFalse(entries.getFirst().getDetail().contains(PASSWORD));

        assertEquals(200, code(change("auth.jwt.access-token-ttl", null)));
        assertEquals(Duration.ofMinutes(15), authProperties.getJwt().getAccessTokenTtl());
        assertFalse(setting("auth.jwt.access-token-ttl").get("overridden").asBoolean());
    }

    @Test
    void nameAndLogoAreShownBeforeSigningIn() throws Exception {
        String uri = "/api/v1/auth/branding";
        assertEquals("CertVault", call(HttpMethod.GET, uri, null, null).at("/data/name").asString());
        assertEquals("", call(HttpMethod.GET, uri, null, null).at("/data/logo").asString());

        // The largest upload the web UI allows
        String logo = "data:image/png;base64," + Base64.getEncoder().encodeToString(new byte[40 * 1024]);
        JsonNode changed = call(HttpMethod.PATCH, URI, token, Map.of("password", PASSWORD, "values",
                Map.of("branding.name", " Example PKI ", "branding.logo", logo)));
        assertEquals(200, code(changed), changed.toString());
        assertTrue(changed.toString().contains("image/png, 40 KB"), changed.toString());
        assertEquals("Example PKI", call(HttpMethod.GET, uri, null, null).at("/data/name").asString());
        assertEquals(logo, call(HttpMethod.GET, uri, null, null).at("/data/logo").asString());
        assertEquals(200, code(change("branding.logo", "https://example.com/logo.svg?v=2")));

        for ( String bad : List.of("javascript:alert(1)", "http://example.com/a.png", "data:text/html;base64,PGI+",
                "data:image/png;base64,\" onerror=", logo + "A".repeat(10_000)) ) {
            assertEquals(422, code(change("branding.logo", bad)), bad.substring(0, 15));
        }
        assertEquals(422, code(change("branding.name", " ")));
        assertEquals(422, code(change("branding.name", "x".repeat(41))));
        assertEquals(200, code(change("branding.logo", "")));
        assertEquals("", call(HttpMethod.GET, uri, null, null).at("/data/logo").asString());
    }

    @Test
    void onlySignedInUsersSeeTheVersion() throws Exception {
        assertEquals(401, code(call(HttpMethod.GET, "/api/v1/user/about", null, null)));
        assertFalse(call(HttpMethod.GET, "/api/v1/user/about", signIn(newUser(AccountTypeConstant.USER)), null)
                .at("/data/version").asString().isBlank());
    }

    @Test
    void followsOtherReplicas() {
        systemSettingMapper.insert(new SystemSetting("pki.crl-base-url", "http://pki.test", "other", LocalDateTime.now()));
        // Written by hand or by another version: ignored, the rest still applies
        systemSettingMapper.insert(new SystemSetting("auth.session.retention-days", "many", "other", LocalDateTime.now()));
        settings.refresh();
        assertEquals("http://pki.test" + PkiExtensions.CRL_PATH, pkiExtensions.options().crlUrl());
        assertEquals(90, authProperties.getSession().getRetentionDays());
        systemSettingMapper.delete(null);
        settings.refresh();
        assertNull(pkiExtensions.options().crlUrl());
    }

    @Test
    void refusesInvalidValues() throws Exception {
        assertEquals(422, code(change("encrypt.rsa.key.private-key", "x")));
        assertEquals(422, code(change("auth.jwt.access-token-ttl", "1s")));
        assertEquals(422, code(change("auth.jwt.access-token-ttl", "soon")));
        assertEquals(422, code(change("audit.retention-days", "-1")));
        assertEquals(422, code(change("pki.base-url", "cv.test")));
        assertEquals(422, code(change("pki.policy-oids", "1.2.3,abc")));
        assertEquals(422, code(change("auth.passkey.origins", "gdutnic.com")));
        // Fine alone, but not together with the origin; nothing of it stays
        Map<String, Object> body = Map.of("password", PASSWORD, "values",
                Map.of("auth.passkey.rp-id", "other.test", "audit.retention-days", "7"));
        assertEquals(422, code(call(HttpMethod.PATCH, URI, token, body)));
        assertEquals(0, systemSettingMapper.selectCount(null));
        assertEquals("180", setting("audit.retention-days").get("value").asString());
        assertEquals("cv.test", call(HttpMethod.GET, "/api/v1/auth/passkey", null, null).at("/data/rpId").asString());

        assertEquals(200, code(change("auth.passkey.enabled", "false")));
        assertFalse(call(HttpMethod.GET, "/api/v1/auth/passkey", null, null).at("/data/enabled").asBoolean());
        assertEquals(200, code(change("auth.passkey.enabled", null)));
        assertTrue(call(HttpMethod.GET, "/api/v1/auth/passkey", null, null).at("/data/enabled").asBoolean());
    }
}
