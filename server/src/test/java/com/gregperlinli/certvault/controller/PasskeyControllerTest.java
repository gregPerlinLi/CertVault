package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.LoginRecord;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.mapper.LoginRecordMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import jakarta.annotation.Resource;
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

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Passkeys end to end with a software authenticator: adding, signing in, confirming, and what must be refused
 *
 * @author gregPerlinLi
 */
@SpringBootTest(properties = "auth.passkey.origins=https://cv.test")
@ActiveProfiles("ci")
class PasskeyControllerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Passw0rd!";
    private static final String ORIGIN = "https://cv.test";
    private static final String KEY = "/api/v1/user/cert/ssl/00000000-0000-0000-0000-000000000000/privkey";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    UserMapper userMapper;
    @Resource
    LoginRecordMapper loginRecordMapper;
    @Resource
    AuditLogMapper auditLogMapper;
    @Resource
    AuditRecorder auditRecorder;

    private MockMvc mvc;
    private String username;

    /** Holds one passkey, like a phone would */
    private static class Device {
        final KeyPair keys;
        final byte[] id = new byte[32];
        String userHandle;
        String origin = ORIGIN;
        String rpId = "cv.test";
        /** User present and verified, attested data only when registering */
        int flags = 0x05;

        Device() throws Exception {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"));
            keys = g.generateKeyPair();
            new SecureRandom().nextBytes(id);
        }

        private byte[] clientData(String type, JsonNode options) {
            return MAPPER.writeValueAsBytes(Map.of("type", type, "challenge", options.get("challenge").asString(),
                    "origin", origin, "crossOrigin", false));
        }

        private byte[] authData(int flags, byte[] attested) throws Exception {
            return ByteBuffer.allocate(37 + attested.length).put(sha(rpId.getBytes(StandardCharsets.UTF_8)))
                    .put((byte) flags).putInt(0).put(attested).array();
        }

        Map<String, Object> create(JsonNode options) throws Exception {
            userHandle = options.at("/user/id").asString();
            ByteArrayOutputStream cose = new ByteArrayOutputStream();
            // {1: 2, 3: -7, -1: 1, -2: x, -3: y}
            cose.writeBytes(new byte[]{(byte) 0xa5, 1, 2, 3, 0x26, 0x20, 1, 0x21, 0x58, 32});
            ECPublicKey pub = (ECPublicKey) keys.getPublic();
            cose.writeBytes(fixed(pub.getW().getAffineX().toByteArray()));
            cose.writeBytes(new byte[]{0x22, 0x58, 32});
            cose.writeBytes(fixed(pub.getW().getAffineY().toByteArray()));
            byte[] attested = ByteBuffer.allocate(18 + id.length + cose.size()).put(new byte[16])
                    .putShort((short) id.length).put(id).put(cose.toByteArray()).array();
            byte[] auth = authData(flags | 0x40, attested);
            ByteArrayOutputStream object = new ByteArrayOutputStream();
            // {"fmt": "none", "attStmt": {}, "authData": ...}
            object.write(0xa3);
            object.writeBytes(text("fmt"));
            object.writeBytes(text("none"));
            object.writeBytes(text("attStmt"));
            object.write(0xa0);
            object.writeBytes(text("authData"));
            object.writeBytes(new byte[]{0x58, (byte) auth.length});
            object.writeBytes(auth);
            return Map.of("id", b64(id), "rawId", b64(id), "type", "public-key", "clientExtensionResults", Map.of(),
                    "response", Map.of("clientDataJSON", b64(clientData("webauthn.create", options)),
                            "attestationObject", b64(object.toByteArray()), "transports", List.of("internal", "hybrid")));
        }

        Map<String, Object> get(JsonNode options) throws Exception {
            byte[] client = clientData("webauthn.get", options);
            byte[] auth = authData(flags, new byte[0]);
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initSign(keys.getPrivate());
            s.update(auth);
            s.update(sha(client));
            return Map.of("id", b64(id), "rawId", b64(id), "type", "public-key", "clientExtensionResults", Map.of(),
                    "response", Map.of("clientDataJSON", b64(client), "authenticatorData", b64(auth),
                            "signature", b64(s.sign()), "userHandle", userHandle));
        }

        private static byte[] text(String s) {
            return ByteBuffer.allocate(s.length() + 1).put((byte) (0x60 + s.length())).put(s.getBytes(StandardCharsets.UTF_8)).array();
        }

        private static byte[] fixed(byte[] v) {
            byte[] out = new byte[32];
            int n = Math.min(v.length, 32);
            System.arraycopy(v, v.length - n, out, 32 - n, n);
            return out;
        }

        private static byte[] sha(byte[] v) throws Exception {
            return MessageDigest.getInstance("SHA-256").digest(v);
        }

        private static String b64(byte[] v) {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(v);
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        username = newUser(AccountTypeConstant.USER);
    }

    private String newUser(AccountTypeConstant role) throws Exception {
        String name = "p" + UUID.randomUUID().toString().substring(0, 8);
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

    private JsonNode post(String uri, String token, Object body) throws Exception {
        return call(HttpMethod.POST, uri, token, body);
    }

    private static int code(JsonNode r) {
        return r.get("code").asInt();
    }

    private String signIn(String user) throws Exception {
        return post("/api/v1/auth/login", null, Map.of("username", user, "password", PASSWORD)).at("/data/accessToken").asString();
    }

    private Device add(String token) throws Exception {
        Device device = new Device();
        JsonNode options = post("/api/v1/user/passkey/options", token, Map.of("password", PASSWORD));
        assertEquals(200, code(options), options.toString());
        JsonNode added = post("/api/v1/user/passkey", token, Map.of("name", "Phone", "credential", device.create(options.get("data"))));
        assertEquals(200, code(added), added.toString());
        return device;
    }

    private JsonNode login(Device device) throws Exception {
        return post("/api/v1/auth/passkey/login", null, device.get(post("/api/v1/auth/passkey/options", null, null).get("data")));
    }

    private Map<String, Object> confirm(Device device, String token) throws Exception {
        return Map.of("passkey", device.get(post("/api/v1/user/passkey/confirm/options", token, null).get("data")));
    }

    @Test
    void addAndSignIn() throws Exception {
        assertTrue(call(HttpMethod.GET, "/api/v1/auth/passkey", null, null).at("/data/enabled").asBoolean());
        String token = signIn(username);
        assertEquals(403, code(post("/api/v1/user/passkey/options", token, Map.of("password", "wrong"))));
        assertEquals(403, code(post("/api/v1/user/passkey/options", token, Map.of())));
        Device device = add(token);

        JsonNode in = login(device);
        assertEquals(200, code(in), in.toString());
        assertEquals(username, in.at("/data/profile/username").asString());
        String session = in.at("/data/accessToken").asString();
        JsonNode list = call(HttpMethod.GET, "/api/v1/user/passkey", session, null);
        assertEquals("Phone", list.at("/data/0/name").asString());
        assertFalse(list.at("/data/0/lastUsedAt").isNull());
        auditRecorder.flush();
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username));
        assertTrue(auditLogMapper.selectList(new QueryWrapper<AuditLog>().eq("action", "LOGIN").eq("subject_uid", user.getId()))
                .stream().anyMatch(a -> a.getDetail().contains("passkey")));

        // Someone else cannot touch it; once removed it no longer works
        String uuid = list.at("/data/0/uuid").asString();
        String other = signIn(newUser(AccountTypeConstant.USER));
        assertEquals(404, code(call(HttpMethod.DELETE, "/api/v1/user/passkey/" + uuid, other, null)));
        assertEquals("Mine", call(HttpMethod.PATCH, "/api/v1/user/passkey/" + uuid, session, Map.of("name", " Mine ")).at("/data/name").asString());
        assertEquals(200, code(call(HttpMethod.DELETE, "/api/v1/user/passkey/" + uuid, session, null)));
        assertEquals(444, code(login(device)));
    }

    @Test
    void refusesForgedAnswers() throws Exception {
        Device device = add(signIn(username));
        // Another website, another domain, no biometrics or PIN
        device.origin = "https://evil.test";
        assertEquals(444, code(login(device)));
        device.origin = ORIGIN;
        device.rpId = "evil.test";
        assertEquals(444, code(login(device)));
        device.rpId = "cv.test";
        device.flags = 0x01;
        assertEquals(444, code(login(device)));
        device.flags = 0x05;
        // Another key claiming the same credential
        Device forged = new Device();
        System.arraycopy(device.id, 0, forged.id, 0, device.id.length);
        forged.userHandle = device.userHandle;
        assertEquals(444, code(login(forged)));
        // A challenge the server never made, and an answer sent twice
        assertEquals(444, code(post("/api/v1/auth/passkey/login", null,
                device.get(MAPPER.valueToTree(Map.of("challenge", "A".repeat(75)))))));
        Map<String, Object> answer = device.get(post("/api/v1/auth/passkey/options", null, null).get("data"));
        assertEquals(200, code(post("/api/v1/auth/passkey/login", null, answer)));
        assertEquals(444, code(post("/api/v1/auth/passkey/login", null, answer)));
    }

    @Test
    void confirmsSensitiveOperations() throws Exception {
        String token = signIn(username);
        Device device = add(token);
        // 404: confirmed, only the certificate does not exist
        assertEquals(403, code(post(KEY, token, Map.of("password", "wrong"))));
        assertEquals(404, code(post(KEY, token, Map.of("password", PASSWORD))));
        Map<String, Object> proof = confirm(device, token);
        assertEquals(404, code(post(KEY, token, proof)));
        // Works once, even though the operation failed
        assertEquals(403, code(post(KEY, token, proof)));
        // Not in another session, not with a sign-in answer, not with someone else's passkey
        assertEquals(403, code(post(KEY, signIn(username), confirm(device, token))));
        assertEquals(403, code(post(KEY, token, Map.of("passkey", device.get(post("/api/v1/auth/passkey/options", null, null).get("data"))))));
        String otherToken = signIn(newUser(AccountTypeConstant.USER));
        Device other = add(otherToken);
        assertEquals(403, code(post(KEY, token, confirm(other, token))));
        // Nor does a confirmation sign anyone in
        assertEquals(444, code(post("/api/v1/auth/passkey/login", null, confirm(device, token).get("passkey"))));

        // Changing the password
        Map<String, Object> change = new HashMap<>(confirm(device, token));
        change.put("newPassword", "N3wPassword!");
        assertEquals(200, code(call(HttpMethod.PATCH, "/api/v1/user/profile", token, change)));
        assertEquals(444, code(post("/api/v1/auth/login", null, Map.of("username", username, "password", PASSWORD))));
        assertEquals(200, code(post("/api/v1/auth/login", null, Map.of("username", username, "password", "N3wPassword!"))));
        // Asking for removal on the own profile does nothing
        call(HttpMethod.PATCH, "/api/v1/user/profile", token, Map.of("removePasskeys", true));
        assertEquals(200, code(login(device)));
    }

    @Test
    void accountsWithoutPassword() throws Exception {
        String token = signIn(username);
        User user = userMapper.selectOne(new QueryWrapper<User>().eq("username", username));
        userMapper.update(null, new UpdateWrapper<User>().eq("id", user.getId()).set("password", null));
        // Long after signing in the first passkey is refused, right after it is not
        loginRecordMapper.update(null, new UpdateWrapper<LoginRecord>().eq("uid", user.getId()).set("login_time", LocalDateTime.now().minusHours(1)));
        assertEquals(403, code(post("/api/v1/user/passkey/options", token, Map.of())));
        loginRecordMapper.update(null, new UpdateWrapper<LoginRecord>().eq("uid", user.getId()).set("login_time", LocalDateTime.now()));
        Device device = add(token);
        // From now on the passkey is needed, for another one and for a password
        assertEquals(403, code(post("/api/v1/user/passkey/options", token, Map.of())));
        assertEquals(200, code(post("/api/v1/user/passkey/options", token, confirm(device, token))));
        assertEquals(422, code(call(HttpMethod.PATCH, "/api/v1/user/profile", token, Map.of("newPassword", "x"))));
        Map<String, Object> first = new HashMap<>(confirm(device, token));
        first.put("newPassword", PASSWORD);
        assertEquals(200, code(call(HttpMethod.PATCH, "/api/v1/user/profile", token, first)));
    }

    @Test
    void adminsAndTokens() throws Exception {
        String token = signIn(username);
        Device device = add(token);
        // API tokens never reach passkeys
        String api = post("/api/v1/user/token", token, Map.of("name", "t", "scopes", List.of("read", "write"))).at("/data/token").asString();
        assertEquals(403, code(call(HttpMethod.GET, "/api/v1/user/passkey", api, null)));
        assertEquals(403, code(post("/api/v1/user/passkey/confirm/options", api, null)));

        String admin = signIn(newUser(AccountTypeConstant.SUPERADMIN));
        assertEquals(200, code(call(HttpMethod.PATCH, "/api/v1/superadmin/user/" + username, admin,
                Map.of("newPassword", PASSWORD, "removePasskeys", true))));
        assertEquals(444, code(login(device)));
        // The new password also ended the session
        device = add(signIn(username));
        assertEquals(200, code(login(device)));
        assertEquals(200, code(call(HttpMethod.DELETE, "/api/v1/superadmin/user/" + username, admin, null)));
        assertEquals(444, code(login(device)));
    }
}
