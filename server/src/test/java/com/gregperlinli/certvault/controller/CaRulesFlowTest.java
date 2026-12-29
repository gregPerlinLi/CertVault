package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.certificate.CaPathTest;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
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

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Who may bind a CA, and which CAs can be issued, imported and renewed
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class CaRulesFlowTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Passw0rd!";
    private static final String BASE = "/api/v1/admin/cert/ca";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    CaMapper caMapper;

    private MockMvc mvc;
    private String user;
    private String owner;
    private String stranger;
    private String superadmin;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        user = "cu" + s;
        userService.createUsers(List.of(account(user, AccountTypeConstant.USER), account("co" + s, AccountTypeConstant.ADMIN),
                account("cs" + s, AccountTypeConstant.ADMIN), account("cx" + s, AccountTypeConstant.SUPERADMIN)));
        owner = token("co" + s);
        stranger = token("cs" + s);
        superadmin = token("cx" + s);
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
                .contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body)))
                .andReturn().getResponse().getContentAsString());
    }

    private static Map<String, Object> request(String parent, boolean allowSubCa, int expiry) {
        Map<String, Object> body = new HashMap<>(Map.of("commonName", "Rules", "country", "CN", "province", "GD",
                "city", "GZ", "organization", "CV", "organizationalUnit", "QA", "algorithm", "EC", "keySize", 384,
                "expiry", expiry, "comment", "rules"));
        body.put("allowSubCa", allowSubCa);
        if ( parent != null ) {
            body.put("caUuid", parent);
        }
        return body;
    }

    private JsonNode issue(String parent, boolean allowSubCa, int expiry) throws Exception {
        return call(post(BASE), owner, request(parent, allowSubCa, expiry));
    }

    private static void refused(JsonNode r, String reason) {
        assertNotEquals(200, r.get("code").asInt());
        assertTrue(r.get("msg").asString().contains(reason), r.toString());
    }

    private static String uuid(JsonNode r) {
        assertEquals(200, r.get("code").asInt(), r.toString());
        return r.at("/data/uuid").asString();
    }

    private Ca stored(String uuid) {
        return caMapper.selectOne(new QueryWrapper<Ca>().eq("uuid", uuid));
    }

    @Test
    void searchIgnoresCase() throws Exception {
        Map<String, Object> body = request(null, true, 3650);
        body.put("comment", "Example Root CA");
        String ca = uuid(call(post(BASE), owner, body));
        for ( String keyword : List.of("root ca", "EXAMPLE", ca.toUpperCase(Locale.ROOT)) ) {
            JsonNode r = call(get(BASE).param("keyword", keyword).param("page", "1").param("limit", "5"), owner, Map.of());
            assertEquals(ca, r.at("/data/list/0/uuid").asString(), keyword + ": " + r);
        }
    }

    @Test
    void onlyTheOwnerOrASuperadminBinds() throws Exception {
        String ca = uuid(issue(null, true, 3650));
        Map<String, String> binding = Map.of("caUuid", ca, "username", user);
        for ( String path : List.of("/bind/create", "/bind/delete") ) {
            assertEquals(403, call(post(BASE + path), stranger, binding).get("code").asInt(), path);
        }
        for ( String path : List.of("/binds/create", "/binds/delete") ) {
            assertEquals(403, call(post(BASE + path), stranger, List.of(binding)).get("code").asInt(), path);
        }
        // One foreign CA refuses the whole batch
        String own = uuid(call(post(BASE), stranger, request(null, true, 100)));
        assertEquals(403, call(post(BASE + "/binds/create"), stranger,
                List.of(Map.of("caUuid", own, "username", user), binding)).get("code").asInt());
        assertEquals(200, call(post(BASE + "/bind/create"), stranger, Map.of("caUuid", own, "username", user)).get("code").asInt());

        for ( String t : List.of(owner, superadmin) ) {
            assertEquals(200, call(post(BASE + "/bind/create"), t, binding).get("code").asInt());
            assertEquals(200, call(post(BASE + "/bind/delete"), t, binding).get("code").asInt());
            assertEquals(200, call(post(BASE + "/binds/create"), t, List.of(binding)).get("code").asInt());
            assertEquals(200, call(post(BASE + "/binds/delete"), t, List.of(binding)).get("code").asInt());
        }
        assertNotEquals(200, call(post(BASE + "/bind/create"), superadmin,
                Map.of("caUuid", UUID.randomUUID().toString(), "username", user)).get("code").asInt());
    }

    @Test
    void levelsAreLimited() throws Exception {
        String root = uuid(issue(null, true, 3650));
        String first = uuid(issue(root, true, 2000));
        refused(issue(first, true, 1000), "cannot issue further CAs");
        String second = uuid(issue(first, false, 1000));
        refused(issue(second, false, 500), "does not allow sub CA");

        // One level too deep, as older versions allowed: renewing it repairs what it promises
        Ca old = stored(second);
        old.setAllowSubCa(true);
        caMapper.updateById(old);
        assertEquals(200, call(put(BASE + "/" + second), owner, Map.of("expiry", 500)).get("code").asInt());
        assertFalse(stored(second).getAllowSubCa());
    }

    @Test
    void importedIntermediateIsNotOverwrittenByRenewal() throws Exception {
        CaPathTest.External ca = CaPathTest.external("Imported", CaPathTest.external("Outside", null, null), 0);
        String uuid = uuid(call(post(BASE + "/import"), owner,
                Map.of("privkey", ca.keyBase64(), "certificate", ca.certBase64(), "comment", "imported")));
        assertFalse(stored(uuid).getAllowSubCa());
        refused(call(put(BASE + "/" + uuid), owner, Map.of("expiry", 500)), "outside this platform");
        assertEquals(ca.certBase64(), stored(uuid).getCert());

        // The list tells it apart from roots, imported ones included
        CaPathTest.External root = CaPathTest.external("Imported Root", null, null);
        String rootUuid = uuid(call(post(BASE + "/import"), owner,
                Map.of("privkey", root.keyBase64(), "certificate", root.certBase64(), "comment", "root")));
        String sub = uuid(issue(rootUuid, false, 500));
        Map<String, Boolean> external = new HashMap<>();
        call(get(BASE + "?page=1&limit=10"), owner, Map.of()).at("/data/list")
                .forEach(c -> external.put(c.get("uuid").asString(), c.get("externalIssuer").asBoolean()));
        assertEquals(Map.of(uuid, true, rootUuid, false, sub, false), external);
    }
}
