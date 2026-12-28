package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.service.interfaces.IUserService;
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

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * What must not let one person into the account or certificates of another
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class AccountSafetyTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String PASSWORD = "Passw0rd!";
    private static final String PROFILE = "/api/v1/user/profile";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    UserMapper userMapper;
    @Resource
    CertificateMapper certificateMapper;

    private MockMvc mvc;
    private String user;
    private String other;
    private String superadmin;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String s = UUID.randomUUID().toString().substring(0, 8);
        user = "su" + s;
        other = "so" + s;
        superadmin = "ss" + s;
        userService.createUsers(List.of(account(user, AccountTypeConstant.USER), account(other, AccountTypeConstant.USER),
                account(superadmin, AccountTypeConstant.SUPERADMIN)));
    }

    private static String mail(String name) {
        return name + "@t.example";
    }

    private static CreateUserDTO account(String name, AccountTypeConstant role) {
        return new CreateUserDTO(name, "Test User", mail(name), PASSWORD, role.getAccountType());
    }

    private JsonNode call(HttpMethod method, String uri, String token, Object body) throws Exception {
        var req = request(method, uri).header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) Firefox/140.0");
        if ( token != null ) {
            req.header("Authorization", "Bearer " + token);
        }
        if ( body != null ) {
            req.contentType(MediaType.APPLICATION_JSON).content(MAPPER.writeValueAsString(body));
        }
        return MAPPER.readTree(mvc.perform(req).andReturn().getResponse().getContentAsString());
    }

    private String login(String name, String password) throws Exception {
        JsonNode r = call(HttpMethod.POST, "/api/v1/auth/login", null, Map.of("username", name, "password", password));
        assertEquals(200, r.get("code").asInt(), r.toString());
        return r.at("/data/accessToken").asString();
    }

    private int code(HttpMethod method, String uri, String token, Object body) throws Exception {
        return call(method, uri, token, body).get("code").asInt();
    }

    private User row(String name) {
        return userMapper.selectOne(new QueryWrapper<User>().eq("username", name));
    }

    private User external(String subject, String email) {
        return userService.resolveExternalUser("idp", subject + user, email, true, null, null);
    }

    @Test
    void aDeletedUsernameIsNotReused() throws Exception {
        String sa = login(superadmin, PASSWORD);
        String hash = row(user).getPassword();
        assertEquals(200, code(HttpMethod.DELETE, "/api/v1/superadmin/user/" + user, sa, null));

        Map<String, Object> again = Map.of("username", user, "displayName", "New", "email", "new-" + mail(user),
                "password", "Other1!", "role", 1);
        JsonNode single = call(HttpMethod.POST, "/api/v1/superadmin/user", sa, again);
        assertEquals(422, single.get("code").asInt(), single.toString());
        assertTrue(single.get("msg").asString().contains("deleted accounts"), single.toString());
        assertEquals(422, code(HttpMethod.POST, "/api/v1/superadmin/users/create", sa, List.of(again)));
        assertTrue(row(user).getDeleted());
        assertEquals(hash, row(user).getPassword());

        // The email address of a deleted account is free
        assertEquals(200, code(HttpMethod.POST, "/api/v1/superadmin/user", sa, Map.of("username", "n" + user,
                "displayName", "New", "email", mail(user), "password", "Other1!", "role", 1)));
    }

    @Test
    void emailAddressesAreUnique() throws Exception {
        String t = login(user, PASSWORD);
        assertEquals(422, code(HttpMethod.PATCH, PROFILE, t, Map.of("email", mail(other).toUpperCase(Locale.ROOT))));
        assertEquals(mail(user), row(user).getEmail());
        String sa = login(superadmin, PASSWORD);
        assertEquals(422, code(HttpMethod.PATCH, "/api/v1/superadmin/user/" + user, sa, Map.of("email", mail(other))));
        assertEquals(422, code(HttpMethod.POST, "/api/v1/superadmin/user", sa, Map.of("username", "n" + user,
                "displayName", "New", "email", mail(other), "password", "Other1!", "role", 1)));
        assertThrows(ParamValidateException.class, () -> userService.createUsers(List.of(
                new CreateUserDTO("a" + user, "A", "same@" + user, PASSWORD, 1),
                new CreateUserDTO("b" + user, "B", "Same@" + user, PASSWORD, 1))));
    }

    @Test
    void anAddressTheUserChangedLinksNothingUntilConfirmed() throws Exception {
        // Set by a superadmin: links
        assertEquals(other, external("1", mail(other).toUpperCase(Locale.ROOT)).getUsername());

        String t = login(user, PASSWORD);
        String claimed = "victim-" + mail(user);
        assertEquals(200, code(HttpMethod.PATCH, PROFILE, t, Map.of("email", claimed)));
        assertFalse(call(HttpMethod.GET, PROFILE, t, null).at("/data/emailConfirmed").asBoolean());
        assertThrows(ParamValidateException.class, () -> external("2", claimed));
        // Saving it again confirms nothing
        assertEquals(200, code(HttpMethod.PATCH, PROFILE, t, Map.of("email", claimed)));
        assertThrows(ParamValidateException.class, () -> external("2", claimed));

        assertEquals(200, code(HttpMethod.PATCH, "/api/v1/superadmin/user/" + user, login(superadmin, PASSWORD),
                Map.of("email", claimed)));
        assertEquals(user, external("2", claimed).getUsername());
        // A linked identity keeps working after another change
        assertEquals(200, code(HttpMethod.PATCH, PROFILE, t, Map.of("email", "x-" + claimed)));
        assertEquals(user, external("2", claimed).getUsername());

        // Duplicates from before this rule are ambiguous
        User twin = row(user);
        twin.setEmail(mail(other));
        userMapper.updateById(twin);
        assertThrows(ParamValidateException.class, () -> external("3", mail(other)));
    }

    @Test
    void aNewPasswordEndsTheOtherSessions() throws Exception {
        String mine = login(user, PASSWORD);
        String thief = login(user, PASSWORD);
        String api = call(HttpMethod.POST, "/api/v1/user/token", mine, Map.of("name", "ci", "scopes", List.of("read"),
                "expiresInDays", 30)).at("/data/token").asString();
        assertFalse(api.isBlank());

        // A wrong password changes nothing
        assertEquals(422, code(HttpMethod.PATCH, PROFILE, mine, Map.of("oldPassword", "no", "newPassword", "Next1!")));
        assertEquals(200, code(HttpMethod.GET, PROFILE, thief, null));
        assertEquals(200, code(HttpMethod.PATCH, PROFILE, mine, Map.of("oldPassword", PASSWORD, "newPassword", "Next1!")));
        assertEquals(200, code(HttpMethod.GET, PROFILE, mine, null));
        assertEquals(401, code(HttpMethod.GET, PROFILE, thief, null));
        assertEquals(200, code(HttpMethod.GET, PROFILE, api, null));

        String sa = login(superadmin, PASSWORD);
        assertEquals(200, code(HttpMethod.PATCH, "/api/v1/superadmin/user/" + user, sa, Map.of("newPassword", "Reset1!")));
        assertEquals(401, code(HttpMethod.GET, PROFILE, mine, null));
        assertEquals(200, code(HttpMethod.GET, PROFILE, api, null));
        assertEquals(200, code(HttpMethod.PATCH, "/api/v1/superadmin/user/" + user, sa,
                Map.of("newPassword", "Reset2!", "revokeTokens", true)));
        assertEquals(401, code(HttpMethod.GET, PROFILE, api, null));
        assertEquals(200, code(HttpMethod.GET, PROFILE, sa, null));
        login(user, "Reset2!");
    }

    @Test
    void theDueFilterReturnsTheMostUrgentFirst() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        Integer uid = row(user).getId();
        for ( int days : new int[]{300, 89, -40, 5, 95, -10} ) {
            Certificate c = new Certificate();
            c.setUuid(UUID.randomUUID().toString());
            c.setAlgorithm("EC");
            c.setKeySize(256);
            c.setPrivkey("-");
            c.setCert("-");
            c.setCaUuid("none");
            c.setOwner(uid);
            c.setComment("d" + days);
            c.setNotBefore(now.minusDays(60));
            c.setNotAfter(now.plusDays(days));
            c.setCreatedAt(now);
            c.setModifiedAt(now);
            c.setDeleted(false);
            certificateMapper.insert(c);
        }
        JsonNode list = call(HttpMethod.GET, "/api/v1/user/cert/ssl?status=due&orderBy=notAfter&isAsc=true&page=1&limit=100",
                login(user, PASSWORD), null).at("/data/list");
        List<String> names = new ArrayList<>();
        list.forEach(c -> names.add(c.get("comment").asString()));
        assertEquals(List.of("d-10", "d5", "d89"), names);
    }
}
