package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Authentication integration tests: login, refresh token rotation, logout and API tokens
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class AuthControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String PASSWORD = "Passw0rd!";

    @Resource
    WebApplicationContext context;

    @Resource
    IUserService userService;

    @Resource
    com.gregperlinli.certvault.config.properties.AuthProperties authProperties;

    private MockMvc mvc;

    private String username;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        username = "u" + UUID.randomUUID().toString().substring(0, 8);
        userService.createUsers(List.of(new CreateUserDTO(username, "Test User", username + "@test.example",
                PASSWORD, AccountTypeConstant.USER.getAccountType())));
    }

    private MockHttpServletResponse login(String account, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) CertVaultCLI/3.0.0")
                        .content(MAPPER.writeValueAsString(java.util.Map.of("username", account, "password", password))))
                .andReturn().getResponse();
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsString());
    }

    private Cookie refreshCookie(MockHttpServletResponse response) {
        Cookie cookie = response.getCookie(authProperties.getRefreshToken().getCookieName());
        assertNotNull(cookie, "refresh token cookie");
        assertTrue(cookie.isHttpOnly());
        return cookie;
    }

    private MockHttpServletResponse get(String uri, String token) throws Exception {
        var req = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(uri);
        if ( token != null ) {
            req.header("Authorization", "Bearer " + token);
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    @Test
    void loginFailsWithWrongPassword() throws Exception {
        JsonNode body = json(login(username, "wrong"));
        assertEquals(444, body.get("code").asInt());
    }

    @Test
    void protectedEndpointRequiresToken() throws Exception {
        MockHttpServletResponse resp = get("/api/v1/user/profile", null);
        assertEquals(401, resp.getStatus());
        assertEquals(401, json(resp).get("code").asInt());

        resp = get("/api/v1/user/profile", "not-a-jwt");
        assertEquals(401, resp.getStatus());
    }

    @Test
    void loginRefreshLogout() throws Exception {
        MockHttpServletResponse loginResp = login(username, PASSWORD);
        JsonNode body = json(loginResp);
        assertEquals(200, body.get("code").asInt());
        String accessToken = body.at("/data/accessToken").asString();
        assertEquals(username, body.at("/data/profile/username").asString());
        Cookie refresh = refreshCookie(loginResp);

        // Access token works
        JsonNode profile = json(get("/api/v1/user/profile", accessToken));
        assertEquals(username, profile.at("/data/username").asString());

        // Role guard
        assertEquals(403, get("/api/v1/admin/users", accessToken).getStatus());

        // Current session is flagged
        JsonNode sessions = json(get("/api/v1/user/session", accessToken));
        assertTrue(sessions.at("/data/list/0/isCurrentSession").asBoolean());
        assertEquals("CertVaultCLI", sessions.at("/data/list/0/browser").asString());

        // Refresh rotates the token
        MockHttpServletResponse refreshResp = mvc.perform(post("/api/v1/auth/refresh").cookie(refresh))
                .andReturn().getResponse();
        assertEquals(200, json(refreshResp).get("code").asInt());
        Cookie rotated = refreshCookie(refreshResp);
        assertNotEquals(refresh.getValue(), rotated.getValue());
        String newAccessToken = json(refreshResp).at("/data/accessToken").asString();

        // Logout ends the session: both access token and refresh token are rejected
        MockHttpServletResponse logoutResp = mvc.perform(delete("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + newAccessToken))
                .andReturn().getResponse();
        assertEquals(200, json(logoutResp).get("code").asInt());
        assertEquals(401, get("/api/v1/user/profile", newAccessToken).getStatus());
        assertEquals(401, get("/api/v1/user/profile", accessToken).getStatus());
        MockHttpServletResponse afterLogout = mvc.perform(post("/api/v1/auth/refresh").cookie(rotated))
                .andReturn().getResponse();
        assertEquals(401, afterLogout.getStatus());
    }

    @Test
    void refreshTokenReuseRevokesSession() throws Exception {
        var grace = authProperties.getRefreshToken();
        MockHttpServletResponse loginResp = login(username, PASSWORD);
        Cookie original = refreshCookie(loginResp);
        String accessToken = json(loginResp).at("/data/accessToken").asString();

        Cookie rotated = refreshCookie(mvc.perform(post("/api/v1/auth/refresh").cookie(original))
                .andReturn().getResponse());

        // Replaying the rotated-out token after the grace period revokes the whole session
        var saved = grace.getReuseGrace();
        grace.setReuseGrace(java.time.Duration.ZERO);
        try {
            Thread.sleep(20);
            assertEquals(401, mvc.perform(post("/api/v1/auth/refresh").cookie(original))
                    .andReturn().getResponse().getStatus());
        } finally {
            grace.setReuseGrace(saved);
        }
        assertEquals(401, mvc.perform(post("/api/v1/auth/refresh").cookie(rotated))
                .andReturn().getResponse().getStatus());
        assertEquals(401, get("/api/v1/user/profile", accessToken).getStatus());
    }

    @Test
    void apiTokenLifecycle() throws Exception {
        String accessToken = json(login(username, PASSWORD)).at("/data/accessToken").asString();

        // A plain user cannot request the admin scope
        JsonNode denied = json(mvc.perform(post("/api/v1/user/token")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ci\",\"scopes\":[\"read\",\"admin\"]}"))
                .andReturn().getResponse());
        assertEquals(403, denied.get("code").asInt());

        JsonNode created = json(mvc.perform(post("/api/v1/user/token")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"ci\",\"scopes\":[\"read\"],\"expiresInDays\":30}"))
                .andReturn().getResponse());
        assertEquals(200, created.get("code").asInt());
        String apiToken = created.at("/data/token").asString();
        String uuid = created.at("/data/info/uuid").asString();
        assertTrue(apiToken.startsWith("cvt_"));

        // Read access works
        assertEquals(username, json(get("/api/v1/user/profile", apiToken)).at("/data/username").asString());
        // Write access is denied for a read-only token
        MockHttpServletResponse write = mvc.perform(patch("/api/v1/user/profile")
                        .header("Authorization", "Bearer " + apiToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"x\"}"))
                .andReturn().getResponse();
        assertEquals(403, write.getStatus());
        // API tokens cannot manage API tokens
        assertEquals(403, get("/api/v1/user/token", apiToken).getStatus());

        // List shows last used time but never the token
        JsonNode list = json(get("/api/v1/user/token", accessToken));
        assertEquals(uuid, list.at("/data/list/0/uuid").asString());
        assertFalse(list.at("/data/list/0/lastUsedAt").isNull());
        assertFalse(list.toString().contains(apiToken));

        // Revoke
        assertEquals(200, json(mvc.perform(delete("/api/v1/user/token/" + uuid)
                        .header("Authorization", "Bearer " + accessToken))
                .andReturn().getResponse()).get("code").asInt());
        assertEquals(401, get("/api/v1/user/profile", apiToken).getStatus());
    }

    private JsonNode createToken(String accessToken, String body) throws Exception {
        return json(mvc.perform(post("/api/v1/user/token")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse());
    }

    private MockHttpServletResponse send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                                         String token, String body) throws Exception {
        req.header("Authorization", "Bearer " + token);
        if ( body != null ) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req).andReturn().getResponse();
    }

    @Test
    void fineGrainedTokenPermissions() throws Exception {
        String accessToken = json(login(username, PASSWORD)).at("/data/accessToken").asString();

        // The catalog lists every permission with its scope
        JsonNode catalog = json(get("/api/v1/user/token/permissions", accessToken));
        assertEquals(200, catalog.get("code").asInt());
        assertTrue(catalog.toString().contains("\"ssl:issue\""));

        // Validation: unknown, missing scope, role too low
        assertEquals(422, createToken(accessToken, "{\"name\":\"x\",\"scopes\":[\"read\"],\"permissions\":[\"nope\"]}").get("code").asInt());
        assertEquals(422, createToken(accessToken, "{\"name\":\"x\",\"scopes\":[\"read\"],\"permissions\":[\"ssl:issue\"]}").get("code").asInt());
        assertEquals(403, createToken(accessToken, "{\"name\":\"x\",\"scopes\":[\"read\",\"admin\"],\"permissions\":[\"ca:view\"]}").get("code").asInt());

        // Read narrowed to the profile: SSL listing is refused, the profile works
        JsonNode profileOnly = createToken(accessToken, "{\"name\":\"p\",\"scopes\":[\"read\"],\"permissions\":[\"profile:read\"]}");
        assertEquals(200, profileOnly.get("code").asInt(), profileOnly.toString());
        assertEquals("[\"profile:read\"]", profileOnly.at("/data/info/permissions").toString());
        String p = profileOnly.at("/data/token").asString();
        assertEquals(200, get("/api/v1/user/profile", p).getStatus());
        MockHttpServletResponse ssl = get("/api/v1/user/cert/ssl", p);
        assertEquals(403, ssl.getStatus());
        assertTrue(ssl.getContentAsString().contains("ssl:read"));

        // Read + write with only tools under write: conversion allowed, issuing refused, reading unrestricted
        String tools = createToken(accessToken, "{\"name\":\"t\",\"scopes\":[\"read\",\"write\"],\"permissions\":[\"tools\"]}")
                .at("/data/token").asString();
        assertNotEquals(403, send(post("/api/v1/user/cert/convert/pem/to/der"), tools, "{\"cert\":\"x\"}").getStatus());
        assertEquals(403, send(post("/api/v1/user/cert/ssl"), tools, "{}").getStatus());
        assertEquals(200, get("/api/v1/user/cert/ssl", tools).getStatus());

        // Private key exports need the explicit permission, even for a plain write token
        String write = createToken(accessToken, "{\"name\":\"w\",\"scopes\":[\"read\",\"write\"]}").at("/data/token").asString();
        MockHttpServletResponse key = send(post("/api/v1/user/cert/ssl/00000000-0000-0000-0000-000000000000/privkey"),
                write, "{\"password\":\"x\"}");
        assertEquals(403, key.getStatus());
        assertTrue(key.getContentAsString().contains("ssl:privkey"));
        String keyToken = createToken(accessToken, "{\"name\":\"k\",\"scopes\":[\"read\",\"write\"],\"permissions\":[\"ssl:privkey\"]}")
                .at("/data/token").asString();
        assertNotEquals(403, send(post("/api/v1/user/cert/ssl/00000000-0000-0000-0000-000000000000/privkey"),
                keyToken, "{\"password\":\"x\"}").getStatus());
        // ...and it only adds: the rest of write stays available
        assertNotEquals(403, send(post("/api/v1/user/cert/convert/pem/to/der"), keyToken, "{\"cert\":\"x\"}").getStatus());
    }

    @Test
    void editAndRotateTokens() throws Exception {
        String accessToken = json(login(username, PASSWORD)).at("/data/accessToken").asString();
        java.time.LocalDateTime at = java.time.LocalDateTime.now().plusDays(10).withNano(0);

        // Exact expiry time; past and too distant times are refused
        assertEquals(422, createToken(accessToken, "{\"name\":\"x\",\"scopes\":[\"read\"],\"expiresAt\":\"2000-01-01T00:00:00\"}").get("code").asInt());
        assertEquals(422, createToken(accessToken, "{\"name\":\"x\",\"scopes\":[\"read\"],\"expiresAt\":\""
                + java.time.LocalDateTime.now().plusDays(4000).withNano(0) + "\"}").get("code").asInt());
        JsonNode created = createToken(accessToken, "{\"name\":\"edit\",\"scopes\":[\"read\"],\"expiresAt\":\"" + at + "\"}");
        assertEquals(200, created.get("code").asInt(), created.toString());
        assertEquals(at, local(created.at("/data/info/expiresAt").asString()));
        String uuid = created.at("/data/info/uuid").asString();
        String value = created.at("/data/token").asString();

        // Edit: name, scopes and permissions; the value keeps working with the new rights
        assertEquals(403, send(post("/api/v1/user/cert/convert/pem/to/der"), value, "{\"cert\":\"x\"}").getStatus());
        JsonNode edited = json(send(patch("/api/v1/user/token/" + uuid), accessToken,
                "{\"name\":\"edited\",\"scopes\":[\"read\",\"write\"],\"permissions\":[\"tools\"]}"));
        assertEquals(200, edited.get("code").asInt(), edited.toString());
        assertEquals("edited", edited.at("/data/name").asString());
        assertEquals("[\"tools\"]", edited.at("/data/permissions").toString());
        assertEquals(at, local(edited.at("/data/expiresAt").asString()), "expiry kept");
        assertNotEquals(403, send(post("/api/v1/user/cert/convert/pem/to/der"), value, "{\"cert\":\"x\"}").getStatus());
        assertEquals(403, send(post("/api/v1/user/cert/ssl"), value, "{}").getStatus());
        // Invalid edits are refused; API tokens cannot edit tokens
        assertEquals(403, json(send(patch("/api/v1/user/token/" + uuid), accessToken, "{\"scopes\":[\"admin\"]}")).get("code").asInt());
        assertEquals(403, send(patch("/api/v1/user/token/" + uuid), value, "{\"name\":\"y\"}").getStatus());

        // Rotate: a new value, the old one stops working, the lifetime (10 days) restarts from now
        JsonNode rotated = json(send(post("/api/v1/user/token/" + uuid + "/rotate"), accessToken, null));
        assertEquals(200, rotated.get("code").asInt(), rotated.toString());
        String newValue = rotated.at("/data/token").asString();
        assertNotEquals(value, newValue);
        assertEquals(uuid, rotated.at("/data/info/uuid").asString());
        assertEquals("edited", rotated.at("/data/info/name").asString());
        assertFalse(rotated.at("/data/info/rotatedAt").isNull());
        java.time.LocalDateTime newExpiry = local(rotated.at("/data/info/expiresAt").asString());
        assertTrue(Math.abs(java.time.Duration.between(java.time.LocalDateTime.now().plusDays(10), newExpiry).toMinutes()) < 2,
                "reset to the original 10-day lifetime: " + newExpiry);
        assertEquals(401, get("/api/v1/user/profile", value).getStatus());
        assertEquals(200, get("/api/v1/user/profile", newValue).getStatus());
        // A new lifetime may be chosen when rotating; "never" stays never
        JsonNode never = json(send(post("/api/v1/user/token/" + uuid + "/rotate"), accessToken, "{\"expiresInDays\":0}"));
        assertTrue(never.at("/data/info/expiresAt").isNull());
        JsonNode stillNever = json(send(post("/api/v1/user/token/" + uuid + "/rotate"), accessToken, null));
        assertTrue(stillNever.at("/data/info/expiresAt").isNull());

        // Revoked tokens cannot be edited or rotated
        send(delete("/api/v1/user/token/" + uuid), accessToken, null);
        assertEquals(422, json(send(post("/api/v1/user/token/" + uuid + "/rotate"), accessToken, null)).get("code").asInt());
        assertEquals(422, json(send(patch("/api/v1/user/token/" + uuid), accessToken, "{\"name\":\"z\"}")).get("code").asInt());
        // Someone else's token is not found
        assertEquals(404, json(send(post("/api/v1/user/token/00000000-0000-0000-0000-000000000000/rotate"), accessToken, null)).get("code").asInt());
    }

    private static java.time.LocalDateTime local(String serialized) {
        return java.time.OffsetDateTime.parse(serialized).atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime();
    }
}
