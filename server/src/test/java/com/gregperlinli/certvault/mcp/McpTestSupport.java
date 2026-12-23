package com.gregperlinli.certvault.mcp;

import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Users, CAs and API tokens for the MCP tests
 *
 * @author gregPerlinLi
 */
public abstract class McpTestSupport {

    protected static final ObjectMapper MAPPER = new ObjectMapper();
    protected static final String PASSWORD = "Passw0rd!";

    protected MockMvc mvc;
    protected String admin;
    protected String user;
    protected String other;

    protected void users(IUserService userService) throws Exception {
        String s = UUID.randomUUID().toString().substring(0, 8);
        admin = "pa" + s;
        user = "pu" + s;
        other = "po" + s;
        userService.createUsers(List.of(
                new CreateUserDTO(admin, "P Admin", admin + "@t.example", PASSWORD, AccountTypeConstant.ADMIN.getAccountType()),
                new CreateUserDTO(user, "P User", user + "@t.example", PASSWORD, AccountTypeConstant.USER.getAccountType()),
                new CreateUserDTO(other, "P Other", other + "@t.example", PASSWORD, AccountTypeConstant.USER.getAccountType())));
    }

    protected String login(String account) throws Exception {
        MockHttpServletResponse r = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) Firefox/140.0")
                .with(req -> { req.setRemoteAddr("203.0.113.10"); return req; })
                .content(MAPPER.writeValueAsString(Map.of("username", account, "password", PASSWORD)))).andReturn().getResponse();
        String token = MAPPER.readTree(r.getContentAsString()).at("/data/accessToken").asString();
        assertEquals(false, token.isEmpty(), r.getContentAsString());
        return token;
    }

    protected JsonNode rest(MockHttpServletRequestBuilder req, String bearer, Object body) throws Exception {
        req.header("Authorization", "Bearer " + bearer);
        if ( body != null ) {
            req.contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body));
        }
        return MAPPER.readTree(mvc.perform(req).andReturn().getResponse().getContentAsString());
    }

    /** A CA issuing SSL certificates, bound to the user */
    protected String boundCa(String forUser) throws Exception {
        String t = login(admin);
        Map<String, Object> base = Map.of("country", "CN", "province", "GD", "city", "GZ", "organization", "CV",
                "organizationalUnit", "QA", "algorithm", "EC", "keySize", 384);
        Map<String, Object> root = new HashMap<>(base);
        root.putAll(Map.of("commonName", "MCP Root", "expiry", 3650, "comment", "MCP Root"));
        JsonNode r = rest(post("/api/v1/admin/cert/ca"), t, root);
        assertEquals(200, r.get("code").asInt(), r.toString());
        String rootUuid = r.at("/data/uuid").asString();
        Map<String, Object> issuing = new HashMap<>(base);
        issuing.putAll(Map.of("commonName", "MCP Issuing", "expiry", 1800, "comment", "MCP Issuing",
                "caUuid", rootUuid, "allowSubCa", false));
        r = rest(post("/api/v1/admin/cert/ca"), t, issuing);
        assertEquals(200, r.get("code").asInt(), r.toString());
        String ca = r.at("/data/uuid").asString();
        r = rest(post("/api/v1/admin/cert/ca/bind/create"), t, Map.of("caUuid", ca, "username", forUser));
        assertEquals(200, r.get("code").asInt(), r.toString());
        return ca;
    }

    /** A new API token of the user */
    protected String token(String account, List<String> scopes, List<String> permissions) throws Exception {
        JsonNode r = rest(post("/api/v1/user/token"), login(account),
                Map.of("name", "mcp-" + UUID.randomUUID().toString().substring(0, 6), "scopes", scopes,
                        "permissions", permissions));
        assertEquals(200, r.get("code").asInt(), r.toString());
        return r.at("/data/token").asString();
    }
}
