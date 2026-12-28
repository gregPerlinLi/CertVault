package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.CertSerial;
import com.gregperlinli.certvault.domain.entities.CrlRow;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.mapper.CertSerialMapper;
import com.gregperlinli.certvault.mapper.CrlMapper;
import com.gregperlinli.certvault.service.RevocationService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.gregperlinli.certvault.utils.CertUtils;
import jakarta.annotation.Resource;
import org.bouncycastle.asn1.x509.CRLNumber;
import org.bouncycastle.asn1.x509.CRLReason;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.cert.X509CRLEntryHolder;
import org.bouncycastle.cert.X509CRLHolder;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.operator.jcajce.JcaContentVerifierProviderBuilder;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * End to end: issue, renew, revoke, publish, delete with revocation, revoke a CA
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class RevocationFlowTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Passw0rd!";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    CertSerialMapper serialMapper;
    @Resource
    CrlMapper crlMapper;
    @Resource
    RevocationService revocationService;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditLogMapper auditLogMapper;

    private MockMvc mvc;
    private String user;
    private String admin;
    private String other;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        user = "ru" + s;
        admin = "ra" + s;
        other = "ro" + s;
        userService.createUsers(List.of(
                new CreateUserDTO(user, "R User", user + "@t.example", PASSWORD, AccountTypeConstant.USER.getAccountType()),
                new CreateUserDTO(admin, "R Admin", admin + "@t.example", PASSWORD, AccountTypeConstant.ADMIN.getAccountType()),
                new CreateUserDTO(other, "R Other", other + "@t.example", PASSWORD, AccountTypeConstant.USER.getAccountType())));
    }

    private String token(String account) throws Exception {
        MockHttpServletResponse r = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) Firefox/140.0")
                .with(req -> { req.setRemoteAddr("203.0.113.9"); return req; })
                .content(MAPPER.writeValueAsString(Map.of("username", account, "password", PASSWORD)))).andReturn().getResponse();
        JsonNode body = MAPPER.readTree(r.getContentAsString());
        assertEquals(200, body.get("code").asInt(), body.toString());
        return body.at("/data/accessToken").asString();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        req.header("Authorization", "Bearer " + token);
        if ( body != null ) {
            req.contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body));
        }
        return MAPPER.readTree(mvc.perform(req).andReturn().getResponse().getContentAsString());
    }

    private static Map<String, Object> subject(String cn) {
        return new HashMap<>(Map.of("commonName", cn, "country", "CN", "province", "GD", "city", "GZ",
                "organization", "CV", "organizationalUnit", "QA"));
    }

    private String ca(String adminToken, String parent) throws Exception {
        Map<String, Object> body = subject(parent == null ? "Rev Root" : "Rev Issuing");
        body.putAll(Map.of("algorithm", "EC", "keySize", 384, "expiry", parent == null ? 3650 : 1800,
                "comment", parent == null ? "root" : "issuing"));
        if ( parent != null ) {
            body.put("caUuid", parent);
            body.put("allowSubCa", false);
        }
        JsonNode r = call(post("/api/v1/admin/cert/ca"), adminToken, body);
        assertEquals(200, r.get("code").asInt(), r.toString());
        return r.at("/data/uuid").asString();
    }

    private String ssl(String token, String caUuid, String cn) throws Exception {
        Map<String, Object> body = subject(cn);
        body.putAll(Map.of("caUuid", caUuid, "algorithm", "EC", "keySize", 256, "expiry", 60, "comment", cn,
                "subjectAltNames", List.of(Map.of("type", "DNS_NAME", "value", cn))));
        JsonNode r = call(post("/api/v1/user/cert/ssl"), token, body);
        assertEquals(200, r.get("code").asInt(), r.toString());
        return r.at("/data/uuid").asString();
    }

    private X509CRLHolder fetchCrl(String caUuid) throws Exception {
        MockHttpServletResponse r = mvc.perform(get("/pki/crl/" + caUuid + ".crl")).andReturn().getResponse();
        assertEquals(200, r.getStatus());
        assertEquals("application/pkix-crl", r.getContentType());
        assertNotNull(r.getHeader("ETag"));
        return new X509CRLHolder(r.getContentAsByteArray());
    }

    private List<CertSerial> serials(String type, String uuid) {
        return serialMapper.selectList(new QueryWrapper<CertSerial>().eq("target_type", type).eq("target_uuid", uuid));
    }

    @Test
    void revokeRenewDeleteAndPublish() throws Exception {
        String adminToken = token(admin);
        String root = ca(adminToken, null);
        String issuing = ca(adminToken, root);
        call(post("/api/v1/admin/cert/ca/bind/create"), adminToken, Map.of("caUuid", issuing, "username", user));
        String userToken = token(user);
        String cert = ssl(userToken, issuing, "rev.example");

        // Serials are recorded at issuance; renewal adds a version, revokeOld revokes the replaced one
        assertEquals(1, serials("SSL", cert).size());
        assertEquals(1, serials("CA", issuing).size());
        assertEquals(root, serials("CA", issuing).getFirst().getIssuerUuid());
        assertEquals(root, serials("CA", root).getFirst().getIssuerUuid(), "a root is its own issuer");
        String v1 = serials("SSL", cert).getFirst().getSerialHex();
        JsonNode renewed = call(put("/api/v1/user/cert/ssl/" + cert), userToken, Map.of("expiry", 30));
        assertEquals(200, renewed.get("code").asInt());
        assertEquals(2, serials("SSL", cert).size());
        String v2 = serials("SSL", cert).stream().map(CertSerial::getSerialHex).filter(x -> !x.equals(v1)).findFirst().orElseThrow();

        // A fresh CA publishes an empty, valid CRL
        X509CertificateHolder issuingCert = CertUtils.parseCertificate(
                call(get("/api/v1/user/cert/ca/" + issuing + "/cer"), userToken, null).get("data").asString());
        X509CRLHolder empty = fetchCrl(issuing);
        assertTrue(empty.getRevokedCertificates().isEmpty());
        assertTrue(empty.isSignatureValid(new JcaContentVerifierProviderBuilder().setProvider("BC").build(issuingCert)));
        BigInteger n0 = CRLNumber.getInstance(empty.getExtension(Extension.cRLNumber).getParsedValue()).getCRLNumber();

        // Another user may not revoke it; a plain user may not use privilegeWithdrawn
        assertEquals(403, call(post("/api/v1/user/cert/ssl/" + cert + "/revoke"), token(other), Map.of("reason", 0)).get("code").asInt());
        assertEquals(403, call(post("/api/v1/user/cert/ssl/" + cert + "/revoke"), userToken, Map.of("reason", 9)).get("code").asInt());
        assertEquals(422, call(post("/api/v1/user/cert/ssl/" + cert + "/revoke"), userToken, Map.of("reason", 6)).get("code").asInt());

        // Revoke the current version only (cessationOfOperation)
        JsonNode revoked = call(post("/api/v1/user/cert/ssl/" + cert + "/revoke"), userToken, Map.of("reason", 5));
        assertEquals(200, revoked.get("code").asInt(), revoked.toString());
        assertEquals(List.of(v2), MAPPER.convertValue(revoked.get("data"), List.class));
        X509CRLHolder crl = fetchCrl(issuing);
        assertNotNull(crl.getRevokedCertificate(new BigInteger(v2, 16)));
        assertNull(crl.getRevokedCertificate(new BigInteger(v1, 16)));
        BigInteger n1 = CRLNumber.getInstance(crl.getExtension(Extension.cRLNumber).getParsedValue()).getCRLNumber();
        assertTrue(n1.compareTo(n0) > 0, "CRL number increases");
        assertEquals(422, call(post("/api/v1/user/cert/ssl/" + cert + "/revoke"), userToken, Map.of("reason", 5)).get("code").asInt(),
                "already revoked");
        assertEquals(422, call(put("/api/v1/user/cert/ssl/" + cert), userToken, Map.of("expiry", 30)).get("code").asInt(),
                "a renewal would bring the same key back");
        assertEquals(2, serials("SSL", cert).size());

        // Key compromise also revokes every earlier version, which shares the key
        JsonNode compromised = call(post("/api/v1/user/cert/ssl/" + cert + "/revoke"), userToken,
                Map.of("reason", 1, "invalidityDate", "2026-12-01T08:00:00"));
        assertEquals(200, compromised.get("code").asInt(), compromised.toString());
        X509CRLEntryHolder old = fetchCrl(issuing).getRevokedCertificate(new BigInteger(v1, 16));
        assertNotNull(old);
        assertEquals(CRLReason.keyCompromise, CRLReason.getInstance(old.getExtensions().getExtension(Extension.reasonCode)
                .getParsedValue()).getValue().intValue());

        // PEM variant and conditional GET
        MockHttpServletResponse pem = mvc.perform(get("/pki/crl/" + issuing + ".pem")).andReturn().getResponse();
        assertTrue(pem.getContentAsString().startsWith("-----BEGIN X509 CRL-----"));
        String etag = mvc.perform(get("/pki/crl/" + issuing + ".crl")).andReturn().getResponse().getHeader("ETag");
        assertEquals(304, mvc.perform(get("/pki/crl/" + issuing + ".crl").header("If-None-Match", etag)).andReturn().getResponse().getStatus());
        assertEquals(404, mvc.perform(get("/pki/crl/00000000-0000-0000-0000-000000000000.crl")).andReturn().getResponse().getStatus());

        // Delete with revocation: an unexpired certificate goes on the CRL, the deleted CA keeps publishing
        String cert2 = ssl(userToken, issuing, "rev2.example");
        String v3 = serials("SSL", cert2).getFirst().getSerialHex();
        assertEquals(200, call(delete("/api/v1/user/cert/ssl/" + cert2 + "?revokeReason=5"), userToken, null).get("code").asInt());
        assertNotNull(fetchCrl(issuing).getRevokedCertificate(new BigInteger(v3, 16)));

        // Audit
        auditRecorder.flush();
        List<AuditLog> audits = auditLogMapper.selectList(new QueryWrapper<AuditLog>().eq("action", "SSL_REVOKE").eq("target_id", cert));
        assertEquals(2, audits.stream().filter(AuditLog::getSuccess).count());
    }

    @Test
    void revokeAnIntermediateCa() throws Exception {
        String adminToken = token(admin);
        String root = ca(adminToken, null);
        String issuing = ca(adminToken, root);
        // A root cannot be revoked
        assertEquals(422, call(post("/api/v1/admin/cert/ca/" + root + "/revoke"), adminToken, Map.of("reason", 0)).get("code").asInt());
        // Renew so the CA has two versions; both go on the parent's CRL
        assertEquals(200, call(put("/api/v1/admin/cert/ca/" + issuing), adminToken, Map.of("expiry", 900)).get("code").asInt());
        JsonNode r = call(post("/api/v1/admin/cert/ca/" + issuing + "/revoke"), adminToken, Map.of("reason", 2));
        assertEquals(200, r.get("code").asInt(), r.toString());
        assertEquals(2, r.get("data").size());
        X509CRLHolder crl = fetchCrl(root);
        for (CertSerial s : serials("CA", issuing)) {
            assertNotNull(crl.getRevokedCertificate(new BigInteger(s.getSerialHex(), 16)));
        }
        assertEquals(422, call(put("/api/v1/admin/cert/ca/" + issuing), adminToken, Map.of("expiry", 900)).get("code").asInt());
        // The revoked CA can no longer issue
        JsonNode cert = call(post("/api/v1/user/cert/ssl"), adminToken, new HashMap<>(Map.of("caUuid", issuing,
                "algorithm", "EC", "keySize", 256, "commonName", "x.example", "country", "CN", "province", "GD",
                "city", "GZ", "organization", "CV", "organizationalUnit", "QA", "expiry", 30)));
        assertNotEquals(200, cert.get("code").asInt());
    }

    @Test
    void concurrentRegenerationKeepsTheNumberMonotonic() throws Exception {
        String adminToken = token(admin);
        String root = ca(adminToken, null);
        revocationService.regenerate(root);
        long before = crlMapper.selectById(root).getCrlNumber();
        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return revocationService.regenerate(root);
            }));
        }
        go.countDown();
        int stored = 0;
        for (Future<Boolean> f : results) {
            stored += f.get(30, TimeUnit.SECONDS) ? 1 : 0;
        }
        pool.shutdown();
        CrlRow after = crlMapper.selectById(root);
        assertEquals(before + stored, after.getCrlNumber(), "each stored CRL advanced the number by exactly one");
        assertTrue(stored >= 1);
        X509CRLHolder served = new X509CRLHolder(after.getDer());
        assertEquals(BigInteger.valueOf(after.getCrlNumber()),
                CRLNumber.getInstance(served.getExtension(Extension.cRLNumber).getParsedValue()).getCRLNumber(),
                "the stored bytes match the stored number");
    }

    @Test
    void backfillRecordsExistingCertificates() throws Exception {
        String adminToken = token(admin);
        String root = ca(adminToken, null);
        serialMapper.delete(new QueryWrapper<CertSerial>().eq("target_uuid", root));
        assertTrue(revocationService.backfill() >= 1);
        assertEquals(1, serials("CA", root).size());
        revocationService.backfill();
        assertEquals(1, serials("CA", root).size(), "the backfill is idempotent");
    }
}
