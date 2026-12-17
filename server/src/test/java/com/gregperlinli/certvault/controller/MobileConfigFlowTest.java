package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.w3c.dom.Element;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static com.gregperlinli.certvault.certificate.MobileConfigTest.parse;
import static com.gregperlinli.certvault.certificate.MobileConfigTest.payloads;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Public CA profiles and password protected identity profiles
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class MobileConfigFlowTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Passw0rd!";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditLogMapper auditLogMapper;

    private MockMvc mvc;
    private String admin;
    private String other;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        admin = "ma" + s;
        other = "mo" + s;
        userService.createUsers(List.of(
                new CreateUserDTO(admin, "M Admin", admin + "@t.example", PASSWORD, AccountTypeConstant.ADMIN.getAccountType()),
                new CreateUserDTO(other, "M Other", other + "@t.example", PASSWORD, AccountTypeConstant.USER.getAccountType())));
    }

    private String token(String account) throws Exception {
        MockHttpServletResponse r = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) Firefox/140.0")
                .with(req -> { req.setRemoteAddr("203.0.113.10"); return req; })
                .content(MAPPER.writeValueAsString(Map.of("username", account, "password", PASSWORD)))).andReturn().getResponse();
        return MAPPER.readTree(r.getContentAsString()).at("/data/accessToken").asString();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        req.header("Authorization", "Bearer " + token);
        if ( body != null ) {
            req.contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body));
        }
        return MAPPER.readTree(mvc.perform(req).andReturn().getResponse().getContentAsString());
    }

    private String create(String token, String path, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("country", "CN", "province", "GD", "city", "GZ",
                "organization", "CV", "organizationalUnit", "QA", "algorithm", "EC", "keySize", 256));
        body.putAll(extra);
        JsonNode r = call(post(path), token, body);
        assertEquals(200, r.get("code").asInt(), r.toString());
        return r.at("/data/uuid").asString();
    }

    @Test
    void caAndIdentityProfiles() throws Exception {
        String t = token(admin);
        String root = create(t, "/api/v1/admin/cert/ca", Map.of("commonName", "MC Root", "expiry", 3650, "comment", "r", "keySize", 384));
        String issuing = create(t, "/api/v1/admin/cert/ca", Map.of("commonName", "MC Issuing", "expiry", 1800,
                "comment", "i", "caUuid", root, "allowSubCa", false, "keySize", 384));
        String leaf = create(t, "/api/v1/user/cert/ssl", Map.of("commonName", "mc.example", "expiry", 30,
                "comment", "l", "caUuid", issuing,
                "subjectAltNames", List.of(Map.of("type", "DNS_NAME", "value", "mc.example"))));

        // Public CA profile: no authentication, the whole chain, root first
        MockHttpServletResponse r = mvc.perform(get("/pki/ca/" + issuing + ".mobileconfig")).andReturn().getResponse();
        assertEquals(200, r.getStatus());
        assertEquals("application/x-apple-aspen-config", r.getContentType());
        assertTrue(r.getHeader("Content-Disposition").startsWith("attachment"));
        Map<String, Element> top = parse(r.getContentAsByteArray());
        assertTrue(top.get("PayloadIdentifier").getTextContent().endsWith(".ca." + issuing));
        assertEquals(List.of("com.apple.security.root", "com.apple.security.pkcs1"),
                payloads(top).stream().map(m -> m.get("PayloadType").getTextContent()).toList());
        assertEquals(404, mvc.perform(get("/pki/ca/00000000-0000-0000-0000-000000000000.mobileconfig"))
                .andReturn().getResponse().getStatus());

        // Identity profile: account password, a key password, and the same ownership rules as a key export
        String path = "/api/v1/user/cert/ssl/" + leaf + "/mobileconfig";
        assertNotEquals(200, call(post(path), t, Map.of("password", "wrong", "p12Password", "k")).get("code").asInt());
        assertEquals(422, call(post(path), t, Map.of("password", PASSWORD, "p12Password", "")).get("code").asInt());
        assertEquals(403, call(post(path), token(other), Map.of("password", PASSWORD, "p12Password", "k")).get("code").asInt());
        JsonNode ok = call(post(path), t, Map.of("password", PASSWORD, "p12Password", "install-me", "includeChain", true));
        assertEquals(200, ok.get("code").asInt(), ok.toString());
        Map<String, Element> identity = parse(Base64.getDecoder().decode(ok.get("data").asString()));
        List<Map<String, Element>> p = payloads(identity);
        assertEquals(List.of("com.apple.security.root", "com.apple.security.pkcs1", "com.apple.security.pkcs12"),
                p.stream().map(m -> m.get("PayloadType").getTextContent()).toList());
        // The PKCS#12 opens with the chosen password and holds the key
        java.security.KeyStore ks = java.security.KeyStore.getInstance("PKCS12");
        ks.load(new java.io.ByteArrayInputStream(Base64.getMimeDecoder().decode(p.get(2).get("PayloadContent").getTextContent())),
                "install-me".toCharArray());
        String alias = ks.aliases().nextElement();
        assertTrue(ks.isKeyEntry(alias));
        assertNotNull(ks.getKey(alias, "install-me".toCharArray()));

        // The key is protected the way the macOS keychain imports: openssl -legacy (RC2-40 certs, 3DES key, SHA-1 MAC)
        org.bouncycastle.pkcs.PKCS12PfxPdu pdu = new org.bouncycastle.pkcs.PKCS12PfxPdu(
                Base64.getMimeDecoder().decode(p.get(2).get("PayloadContent").getTextContent()));
        assertEquals(org.bouncycastle.asn1.oiw.OIWObjectIdentifiers.idSHA1, pdu.getMacAlgorithmID().getAlgorithm());
        assertEquals(2048, pdu.toASN1Structure().getMacData().getIterationCount().intValue());

        JsonNode noChain = call(post(path), t, Map.of("password", PASSWORD, "p12Password", "k", "includeChain", false));
        assertEquals(1, payloads(parse(Base64.getDecoder().decode(noChain.get("data").asString()))).size());

        auditRecorder.flush();
        List<AuditLog> audits = auditLogMapper.selectList(new QueryWrapper<AuditLog>()
                .eq("action", "SSL_PRIVKEY_EXPORT").eq("target_id", leaf));
        assertTrue(audits.stream().filter(AuditLog::getSuccess).count() >= 2);
        assertTrue(audits.stream().anyMatch(a -> !a.getSuccess()), "failed attempts are audited too");
    }

    @Test
    void ed25519IsRejectedForApple() throws Exception {
        String t = token(admin);
        String root = create(t, "/api/v1/admin/cert/ca", Map.of("commonName", "MC Ed Root", "expiry", 3650,
                "comment", "e", "algorithm", "Ed25519"));
        String leaf = create(t, "/api/v1/user/cert/ssl", Map.of("commonName", "ed.example", "expiry", 30,
                "comment", "l", "caUuid", root, "algorithm", "Ed25519",
                "subjectAltNames", List.of(Map.of("type", "DNS_NAME", "value", "ed.example"))));
        MockHttpServletResponse r = mvc.perform(get("/pki/ca/" + root + ".mobileconfig")).andReturn().getResponse();
        assertEquals(422, r.getStatus());
        assertTrue(r.getContentAsString().contains("Ed25519"));
        assertEquals(422, call(post("/api/v1/user/cert/ssl/" + leaf + "/mobileconfig"), t,
                Map.of("password", PASSWORD, "p12Password", "k")).get("code").asInt());
        // Other formats are unaffected
        assertEquals(200, mvc.perform(get("/pki/ca/" + root + ".crt")).andReturn().getResponse().getStatus());
    }
}
