package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.CaCertificate;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.mapper.CaCertificateMapper;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.service.CaCertificateService;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.gregperlinli.certvault.utils.CertUtils;
import jakarta.annotation.Resource;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.cert.X509CRLHolder;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSSignedData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.security.cert.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Cross-signing end to end: both uses, chains per root, approval by the other owner, ending it again
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class CrossSignFlowTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Passw0rd!";
    private static final String ADMIN = "/api/v1/admin/cert";
    private static final String USER = "/api/v1/user/cert";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    CaMapper caMapper;
    @Resource
    CaCertificateMapper caCertificateMapper;
    @Resource
    CaCertificateService caCertificateService;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditLogMapper auditLogMapper;

    private MockMvc mvc;
    private String alice;
    private String bob;
    private String carol;
    private String root;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        userService.createUsers(List.of(account("xa" + s, AccountTypeConstant.ADMIN), account("xb" + s, AccountTypeConstant.ADMIN),
                account("xc" + s, AccountTypeConstant.ADMIN), account("xs" + s, AccountTypeConstant.SUPERADMIN)));
        alice = token("xa" + s);
        bob = token("xb" + s);
        carol = token("xc" + s);
        root = token("xs" + s);
    }

    private static CreateUserDTO account(String name, AccountTypeConstant role) {
        return new CreateUserDTO(name, name, name + "@t.example", PASSWORD, role.getAccountType());
    }

    private String token(String account) throws Exception {
        return MAPPER.readTree(mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) Firefox/140.0")
                .with(req -> { req.setRemoteAddr("203.0.113.9"); return req; })
                .content(MAPPER.writeValueAsString(Map.of("username", account, "password", PASSWORD))))
                .andReturn().getResponse().getContentAsString()).at("/data/accessToken").asString();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        return MAPPER.readTree(mvc.perform(req.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(body == null ? "" : MAPPER.writeValueAsString(body)))
                .andReturn().getResponse().getContentAsString());
    }

    private static JsonNode ok(JsonNode r) {
        assertEquals(200, r.get("code").asInt(), r.toString());
        return r.get("data");
    }

    private static void refused(JsonNode r, String reason) {
        assertNotEquals(200, r.get("code").asInt(), r.toString());
        assertTrue(r.get("msg").asString().contains(reason), r.toString());
    }

    private static Map<String, Object> subject(String cn, String algorithm, int days) {
        return new HashMap<>(Map.of("commonName", cn, "country", "CN", "province", "GD", "city", "GZ", "organization", "CV",
                "organizationalUnit", "QA", "algorithm", algorithm, "keySize", algorithm.equals("RSA") ? 2048 : 384,
                "expiry", days, "comment", cn));
    }

    private String ca(String token, String cn, String algorithm, String parent, boolean allowSubCa) throws Exception {
        Map<String, Object> body = subject(cn + " " + UUID.randomUUID().toString().substring(0, 6), algorithm,
                parent == null ? 3650 : allowSubCa ? 2000 : 1800);
        body.put("allowSubCa", allowSubCa);
        if ( parent != null ) {
            body.put("caUuid", parent);
        }
        return ok(call(post(ADMIN + "/ca"), token, body)).get("uuid").asString();
    }

    private String ssl(String token, String ca) throws Exception {
        Map<String, Object> body = subject("www.example.com", "EC", 60);
        body.put("caUuid", ca);
        body.put("subjectAltNames", List.of(Map.of("type", "DNS_NAME", "value", "www.example.com")));
        return ok(call(post(USER + "/ssl"), token, body)).get("uuid").asString();
    }

    private static Map<String, Object> spec(String subject, String issuer) {
        return new HashMap<>(Map.of("subjectUuid", subject, "issuerUuid", issuer, "expiry", 1095, "password", PASSWORD));
    }

    private List<X509Certificate> chain(String token, String path, String anchor, boolean withRoot) throws Exception {
        String b64 = ok(call(get(USER + path + "/cer?isChain=true&needRootCa=" + withRoot
                + (anchor == null ? "" : "&anchor=" + anchor)), token, null)).asString();
        List<X509Certificate> out = new ArrayList<>();
        for ( Certificate c : CertificateFactory.getInstance("X.509")
                .generateCertificates(new ByteArrayInputStream(Base64.getDecoder().decode(b64))) ) {
            out.add((X509Certificate) c);
        }
        return out;
    }

    private X509Certificate current(String ca) throws Exception {
        return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(
                CertUtils.parseCertificate(stored(ca).getCert()).getEncoded()));
    }

    private Ca stored(String uuid) {
        return caMapper.selectOne(new QueryWrapper<Ca>().eq("uuid", uuid));
    }

    private static void trusts(X509Certificate anchor, List<X509Certificate> sent) throws Exception {
        PKIXParameters params = new PKIXParameters(Set.of(new TrustAnchor(anchor, null)));
        params.setRevocationEnabled(false);
        CertPathValidator.getInstance("PKIX").validate(CertificateFactory.getInstance("X.509").generateCertPath(sent), params);
    }

    private Set<String> anchors(String token, String path) throws Exception {
        Set<String> out = new HashSet<>();
        ok(call(get(USER + path + "/chains"), token, null)).forEach(c -> out.add(c.get("anchor").asString()));
        return out;
    }

    private int bundled(String ca) throws Exception {
        var r = mvc.perform(get("/pki/ca/" + ca + ".p7c")).andReturn().getResponse();
        if ( r.getStatus() == 404 ) {
            return 0;
        }
        assertEquals("application/pkcs7-mime", r.getContentType());
        return new CMSSignedData(r.getContentAsByteArray()).getCertificates().getMatches(null).size();
    }

    @Test
    void replacingARoot() throws Exception {
        String oldRoot = ca(alice, "Old Root", "RSA", null, true);
        String newRoot = ca(alice, "New Root", "EC", null, true);
        String issuing = ca(alice, "Issuing", "EC", newRoot, false);
        String leaf = ssl(alice, issuing);
        assertEquals(0, bundled(newRoot));

        JsonNode preview = ok(call(post(ADMIN + "/cross/preview"), alice, spec(newRoot, oldRoot)));
        assertTrue(preview.get("approver").isNull());
        assertEquals(1, preview.get("subCas").asInt());
        assertTrue(preview.get("issuerRoot").asString().startsWith("Old Root"));
        Map<String, Object> wrong = spec(newRoot, oldRoot);
        wrong.put("password", "nope");
        refused(call(post(ADMIN + "/cross"), alice, wrong), "Password");
        JsonNode signed = ok(call(post(ADMIN + "/cross"), alice, spec(newRoot, oldRoot)));

        X509CertificateHolder cross = CertUtils.parseCertificate(signed.get("cert").asString());
        X509CertificateHolder self = CertUtils.parseCertificate(stored(newRoot).getCert());
        assertArrayEquals(self.getSubject().getEncoded(), cross.getSubject().getEncoded());
        assertEquals(self.getSubjectPublicKeyInfo(), cross.getSubjectPublicKeyInfo());
        assertEquals(self.getExtension(Extension.subjectKeyIdentifier), cross.getExtension(Extension.subjectKeyIdentifier));

        assertEquals(Set.of(newRoot, oldRoot), anchors(alice, "/ssl/" + leaf));
        // The default chain does not change
        List<X509Certificate> usual = chain(alice, "/ssl/" + leaf, null, false);
        assertEquals(2, usual.size());
        trusts(current(newRoot), usual);
        List<X509Certificate> old = chain(alice, "/ssl/" + leaf, oldRoot, false);
        assertEquals(3, old.size());
        trusts(current(oldRoot), old);
        assertEquals(4, chain(alice, "/ssl/" + leaf, oldRoot, true).size());
        assertThrows(CertPathValidatorException.class, () -> trusts(current(oldRoot), usual));
        assertEquals(1, bundled(newRoot));

        // Only renewal once it exists; the replaced one is no longer exported
        refused(call(post(ADMIN + "/cross"), alice, spec(newRoot, oldRoot)), "already has a valid cross certificate");
        Map<String, Object> renewal = spec(newRoot, oldRoot);
        renewal.put("renewal", true);
        ok(call(post(ADMIN + "/cross"), alice, renewal));
        assertEquals(1, bundled(newRoot));
        assertEquals(2, caCertificateMapper.selectCount(new QueryWrapper<CaCertificate>().eq("ca_uuid", newRoot).eq("kind", "CROSS")));

        // Mutual cross-signing does not loop
        ok(call(post(ADMIN + "/cross"), alice, spec(oldRoot, newRoot)));
        assertEquals(2, ok(call(get(ADMIN + "/cross"), alice, null)).size());
        assertEquals(0, ok(call(get(ADMIN + "/cross"), carol, null)).size());

        // The chain tool shows both ways, whether or not the cross certificate was supplied
        for ( String anchor : List.of(oldRoot, newRoot) ) {
            String sent = ok(call(get(USER + "/ssl/" + leaf + "/cer?isChain=true&needRootCa=false&anchor=" + anchor), alice, null)).asString();
            JsonNode result = ok(call(post(USER + "/chain/analyze"), alice, Map.of("chain", sent)));
            assertEquals("COMPLETE", result.get("status").asString());
            assertEquals(1, result.get("alternatives").size());
            JsonNode other = result.get("alternatives").get(0);
            assertEquals("COMPLETE", other.get("status").asString());
            assertTrue(other.get("rootPlatform").asBoolean());
            assertEquals(Set.of(oldRoot, newRoot), Set.of(root(result), root(other)));
            assertEquals(0, result.get("unrelated").size());
        }
        // A cross-signed root on its own: itself, and the chain through its cross certificate
        JsonNode alone = ok(call(post(USER + "/chain/analyze"), alice, Map.of("chain", stored(newRoot).getCert())));
        assertEquals(1, alone.get("chain").size());
        assertEquals(1, alone.get("alternatives").size());
        assertEquals(2, alone.get("alternatives").get(0).get("chain").size());
        assertEquals(oldRoot, root(alone.get("alternatives").get(0)));
        assertEquals(Set.of(newRoot, oldRoot), anchors(alice, "/ssl/" + leaf));
        assertEquals(Set.of(newRoot, oldRoot), anchors(alice, "/ca/" + oldRoot));
    }

    private static String root(JsonNode chain) {
        JsonNode certs = chain.get("chain");
        return certs.get(certs.size() - 1).at("/platformCa/uuid").asString();
    }

    @Test
    void keepingCertificatesOfAnIntermediate() throws Exception {
        String oldRoot = ca(alice, "Old Root", "EC", null, true);
        String issuing = ca(alice, "Issuing", "EC", oldRoot, false);
        String leaf = ssl(alice, issuing);
        String newRoot = ca(alice, "New Root", "RSA", null, true);
        refused(call(post(ADMIN + "/cross"), alice, spec(issuing, oldRoot)), "already issued by");
        refused(call(post(ADMIN + "/cross"), alice, spec(oldRoot, issuing)), "below the CA");
        refused(call(post(ADMIN + "/cross"), alice, spec(issuing, issuing)), "itself");
        JsonNode cross = ok(call(post(ADMIN + "/cross"), alice, spec(issuing, newRoot)));
        assertEquals(0, CertUtils.getPathLen(CertUtils.parseCertificate(cross.get("cert").asString())));
        trusts(current(newRoot), chain(alice, "/ssl/" + leaf, newRoot, false));

        // Revoking it ends this path only
        String url = ADMIN + "/ca/" + issuing + "/certificates/" + cross.get("uuid").asString();
        refused(call(post(url + "/revoke"), alice, Map.of("reason", 1)), "revoke the CA itself");
        refused(call(post(url + "/revoke"), carol, Map.of("reason", 4)), "not yours");
        ok(call(post(url + "/revoke"), alice, Map.of("reason", 4)));
        assertEquals(Set.of(oldRoot), anchors(alice, "/ssl/" + leaf));
        refused(call(get(USER + "/ssl/" + leaf + "/cer?isChain=true&anchor=" + newRoot), alice, null), "no valid chain");
        assertTrue(stored(issuing).getAvailable());
        ssl(alice, issuing);
        BigInteger serial = new BigInteger(cross.get("serial").asString(), 16);
        assertNotNull(new X509CRLHolder(mvc.perform(get("/pki/crl/" + newRoot + ".crl")).andReturn().getResponse()
                .getContentAsByteArray()).getRevokedCertificate(serial));
        assertNull(new X509CRLHolder(mvc.perform(get("/pki/crl/" + oldRoot + ".crl")).andReturn().getResponse()
                .getContentAsByteArray()).getRevokedCertificate(serial));

        // Unpublishing keeps it valid but out of exports; revoking the CA takes every certificate along
        JsonNode again = ok(call(post(ADMIN + "/cross"), alice, spec(issuing, newRoot)));
        ok(call(patch(ADMIN + "/ca/" + issuing + "/certificates/" + again.get("uuid").asString()), alice, Map.of("published", false)));
        assertEquals(Set.of(oldRoot), anchors(alice, "/ssl/" + leaf));
        ok(call(post(ADMIN + "/ca/" + issuing + "/revoke"), alice, Map.of("reason", 2)));
        assertNotNull(new X509CRLHolder(mvc.perform(get("/pki/crl/" + newRoot + ".crl")).andReturn().getResponse()
                .getContentAsByteArray()).getRevokedCertificate(new BigInteger(again.get("serial").asString(), 16)));
    }

    @Test
    void theOtherOwnerApproves() throws Exception {
        String mine = ca(alice, "Alice Root", "EC", null, true);
        String theirs = ca(bob, "Bob Root", "EC", null, true);
        refused(call(post(ADMIN + "/cross"), alice, spec(mine, theirs)), "Ask its owner");
        refused(call(post(ADMIN + "/cross"), carol, spec(mine, theirs)), "Neither");
        refused(call(post(ADMIN + "/cross/request"), carol, spec(mine, theirs)), "Neither");
        assertFalse(ok(call(post(ADMIN + "/cross/preview"), alice, spec(mine, theirs))).get("approver").isNull());

        JsonNode request = ok(call(post(ADMIN + "/cross/request"), alice, spec(mine, theirs)));
        String url = ADMIN + "/cross/request/" + request.get("uuid").asString();
        assertEquals("PENDING", request.get("status").asString());
        assertFalse(request.get("canDecide").asBoolean());
        refused(call(post(ADMIN + "/cross/request"), alice, spec(mine, theirs)), "open request");
        refused(call(post(url + "/sign"), alice, Map.of("password", PASSWORD)), "not been approved");
        refused(call(post(url + "/decision"), alice, Map.of("approve", true)), "Only the owner");
        refused(call(post(url + "/decision"), carol, Map.of("approve", true)), "Only the owner");
        assertEquals(1, ok(call(get(ADMIN + "/cross/request/count"), bob, null)).asInt());
        assertEquals(0, ok(call(get(ADMIN + "/cross/request?open=true"), carol, null)).get("total").asInt());

        assertEquals("APPROVED", ok(call(post(url + "/decision"), bob, Map.of("approve", true, "note", "fine"))).get("status").asString());
        assertEquals(0, ok(call(get(ADMIN + "/cross/request/count"), bob, null)).asInt());
        assertEquals(1, ok(call(get(ADMIN + "/cross/request/count"), alice, null)).asInt());
        refused(call(post(url + "/sign"), bob, Map.of("password", PASSWORD)), "not yours");
        refused(call(post(url + "/sign"), alice, Map.of("password", "nope")), "Password");
        ok(call(post(url + "/sign"), alice, Map.of("password", PASSWORD)));
        refused(call(post(url + "/sign"), alice, Map.of("password", PASSWORD)), "closed");
        assertEquals(Set.of(mine, theirs), anchors(alice, "/ca/" + mine));
        // Both sides see the other CA, enough to draw it
        for ( String t : List.of(alice, bob) ) {
            JsonNode link = ok(call(get(ADMIN + "/cross"), t, null)).get(0);
            assertEquals(t.equals(alice), link.at("/subject/mine").asBoolean());
            assertEquals(t.equals(bob), link.at("/issuer/mine").asBoolean());
            assertTrue(link.at("/issuer/root").asBoolean());
            assertTrue(link.at("/issuer/available").asBoolean());
            assertFalse(link.at("/issuer/notBefore").isNull());
        }

        // The signing side can end it too, and an approval can be withdrawn before it is used
        JsonNode signed = ok(call(get(ADMIN + "/ca/" + theirs + "/certificates"), bob, null)).get("signed");
        assertEquals(1, signed.size());
        ok(call(post(ADMIN + "/ca/" + mine + "/certificates/" + signed.get(0).get("uuid").asString() + "/revoke"), bob, Map.of("reason", 9)));
        String second = ADMIN + "/cross/request/" + ok(call(post(ADMIN + "/cross/request"), alice, spec(theirs, mine))).get("uuid").asString();
        ok(call(post(second + "/decision"), root, Map.of("approve", true)));
        ok(call(post(second + "/decision"), bob, Map.of("approve", false)));
        refused(call(post(second + "/sign"), alice, Map.of("password", PASSWORD)), "closed");
        String third = ADMIN + "/cross/request/" + ok(call(post(ADMIN + "/cross/request"), alice, spec(theirs, mine))).get("uuid").asString();
        ok(call(delete(third), alice, null));
        refused(call(post(third + "/decision"), bob, Map.of("approve", true)), "closed");

        // Superadmins need nobody
        ok(call(post(ADMIN + "/cross"), root, spec(theirs, mine)));
        auditRecorder.flush();
        for ( String action : List.of("CA_CROSS_SIGN", "CA_CROSS_REQUEST", "CA_CROSS_APPROVE", "CA_CROSS_REJECT", "CA_CROSS_CANCEL") ) {
            assertTrue(auditLogMapper.exists(new QueryWrapper<AuditLog>().eq("action", action)
                    .in("target_id", mine, theirs)), action);
        }
    }

    @Test
    void levelsMustFit() throws Exception {
        String big = ca(alice, "Big Root", "EC", null, true);
        String top = ca(alice, "Top", "EC", big, true);
        ca(alice, "Below", "EC", top, false);
        String other = ca(alice, "Other Root", "EC", null, true);
        String otherTop = ca(alice, "Other Top", "EC", other, true);
        refused(call(post(ADMIN + "/cross"), alice, spec(big, otherTop)), "too few levels");
        refused(call(post(ADMIN + "/cross"), alice, spec(top, otherTop)), "too few levels");
        assertEquals(1, ok(call(post(ADMIN + "/cross/preview"), alice, spec(top, other))).get("pathLen").asInt());
        String issuingOnly = ca(alice, "Issuing", "EC", other, false);
        refused(call(post(ADMIN + "/cross"), alice, spec(top, issuingOnly)), "not allowed to sign");
        String ed = ca(alice, "Ed Root", "Ed25519", null, true);
        assertTrue(ok(call(post(ADMIN + "/cross/preview"), alice, spec(ed, other))).get("appleUnsupported").asBoolean());
        ok(call(post(ADMIN + "/cross"), alice, spec(ed, other)));
        ok(call(post(ADMIN + "/cross"), alice, spec(other, ed)));
        assertEquals(Set.of(ed, other), anchors(alice, "/ca/" + other));
    }

    @Test
    void currentCertificatesAreRecorded() throws Exception {
        String ca = ca(alice, "Root", "EC", null, true);
        String sub = ca(alice, "Sub", "EC", ca, false);
        ok(call(put(ADMIN + "/ca/" + sub), alice, Map.of("expiry", 900)));
        JsonNode list = ok(call(get(ADMIN + "/ca/" + sub + "/certificates"), alice, null)).get("certificates");
        assertEquals(2, list.size());
        assertTrue(list.get(0).get("current").asBoolean());
        assertFalse(list.get(1).get("current").asBoolean());
        assertEquals("PARENT", list.get(0).get("kind").asString());
        refused(call(get(ADMIN + "/ca/" + sub + "/certificates"), carol, null), "not yours");
        // CAs from before the table existed
        caCertificateMapper.delete(new QueryWrapper<CaCertificate>().eq("ca_uuid", ca));
        caCertificateService.syncAll();
        caCertificateService.syncAll();
        assertEquals(1, caCertificateMapper.selectCount(new QueryWrapper<CaCertificate>().eq("ca_uuid", ca)));
        assertEquals("SELF", caCertificateService.of(ca).getFirst().getKind());
    }
}
