package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.constant.AccountTypeConstant;
import com.gregperlinli.certvault.domain.dto.CreateUserDTO;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.entities.UserGroup;
import com.gregperlinli.certvault.mapper.AuditLogMapper;
import com.gregperlinli.certvault.mapper.UserGroupMapper;
import com.gregperlinli.certvault.mapper.UserMapper;
import com.gregperlinli.certvault.mcp.McpTestSupport;
import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Roles through groups, and groups from sign-in providers
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class GroupFlowTest extends McpTestSupport {

    private static final String GROUPS = "/api/v1/superadmin/group";
    /** Listed in the environment of the tests */
    private static final String IDP = "oidc";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    GroupService groupService;
    @Resource
    UserMapper userMapper;
    @Resource
    UserGroupMapper groupMapper;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditLogMapper auditLogMapper;

    private String superadmin;
    private String sa;
    private String tag;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        users(userService);
        tag = UUID.randomUUID().toString().substring(0, 8);
        superadmin = "ps" + tag;
        userService.createUsers(List.of(new CreateUserDTO(superadmin, "P Super", superadmin + "@t.example", PASSWORD,
                AccountTypeConstant.SUPERADMIN.getAccountType())));
        sa = login(superadmin);
    }

    private static int code(JsonNode r) {
        return r.get("code").asInt();
    }

    private static JsonNode ok(JsonNode r) {
        assertEquals(200, code(r), r.toString());
        return r.get("data");
    }

    private User row(String name) {
        return userMapper.selectOne(new QueryWrapper<User>().eq("username", name));
    }

    private int role(String name) {
        return row(name).getRole();
    }

    private Map<String, Object> group(String name, Integer role, String... external) {
        Map<String, Object> g = new HashMap<>(Map.of("name", name + " " + tag, "mappings",
                Arrays.stream(external).map(e -> Map.of("provider", IDP, "name", e)).toList()));
        g.put("role", role);
        return Map.of("group", g, "password", PASSWORD);
    }

    private String create(String name, Integer role, String... external) throws Exception {
        return ok(rest(post(GROUPS), sa, group(name, role, external))).get("uuid").asString();
    }

    private JsonNode members(String uuid, String action, String... names) throws Exception {
        return rest(post(GROUPS + "/" + uuid + "/member" + action), sa, Map.of("usernames", List.of(names)));
    }

    private void sync(String name, boolean autoCreate, String... groups) {
        groupService.syncExternal(row(name), IDP, List.of(groups), autoCreate);
    }

    @Test
    void theHighestRoleCounts() throws Exception {
        String session = login(user);
        assertEquals(403, code(rest(get("/api/v1/admin/users"), session, null)));
        String admins = create("Admins", 2), plain = create("Plain", null);
        ok(members(admins, "", user, other));
        ok(members(plain, "", user));
        assertEquals(2, role(user));
        assertEquals(401, code(rest(get("/api/v1/user/profile"), session, null)), "signed out");
        session = login(user);
        assertEquals(200, code(rest(get("/api/v1/admin/users"), session, null)));
        JsonNode me = ok(rest(get("/api/v1/user/profile"), session, null));
        assertEquals(1, me.get("ownRole").asInt());
        assertEquals(2, me.get("groups").size());

        // The own role changes below, the group still raises it
        ok(rest(patch("/api/v1/superadmin/user/role"), sa, Map.of("username", other, "role", 3)));
        assertEquals(3, role(other));
        ok(rest(patch("/api/v1/superadmin/users/role"), sa, List.of(Map.of("username", other, "role", 1))));
        assertEquals(2, role(other));
        assertEquals(1, row(other).getOwnRole());

        // Saving the profile leaves it alone
        ok(rest(patch("/api/v1/user/profile"), session, Map.of("displayName", "Renamed")));
        assertEquals(2, role(user));

        ok(members(admins, "/remove", user));
        assertEquals(1, role(user));
        ok(rest(put(GROUPS + "/" + admins), sa, group("Admins", null)));
        assertEquals(1, role(other));
        ok(rest(put(GROUPS + "/" + admins), sa, group("Admins", 2)));
        assertEquals(2, role(other));
        ok(rest(delete(GROUPS + "/" + admins), sa, null));
        assertEquals(1, role(other));
        assertEquals(404, code(rest(get(GROUPS + "/" + admins + "/member"), sa, null)));

        auditRecorder.flush();
        AuditLog deleted = auditLogMapper.selectOne(new QueryWrapper<AuditLog>().eq("target_id", admins).eq("action", "GROUP_DELETE"));
        assertEquals("Admins " + tag, deleted.getTargetName());
        JsonNode inbox = ok(rest(get("/api/v1/user/message?category=ACCOUNT"), login(user), null)).get("list");
        assertEquals("ROLE_CHANGED", inbox.get(0).get("kind").asString());
        assertEquals(1, inbox.get(0).at("/data/to").asInt());
        assertEquals(2, inbox.size());
    }

    @Test
    void onlyConfirmedSuperadminsHandOutTheHighestRole() throws Exception {
        assertEquals(403, code(rest(get(GROUPS), login(admin), null)));
        assertEquals(403, code(rest(get(GROUPS), token(superadmin, List.of("read", "write", "admin"), List.of()), null)));

        Map<String, Object> unconfirmed = new HashMap<>(group("Root", 3));
        unconfirmed.put("password", "wrong");
        assertEquals(403, code(rest(post(GROUPS), sa, unconfirmed)));
        String root = create("Root", 3);
        Map<String, Object> linked = new HashMap<>(group("Root", 3, "/ops"));
        linked.remove("password");
        assertEquals(403, code(rest(put(GROUPS + "/" + root), sa, linked)), "new people get it");
        ok(rest(put(GROUPS + "/" + root), sa, group("Root", 3, "/ops")));
        // Nothing about who gets it: no confirmation
        ok(rest(put(GROUPS + "/" + root), sa, linked));

        assertEquals(422, code(rest(post(GROUPS), sa, group("Root", 2))), "name taken");
        assertEquals(422, code(rest(post(GROUPS), sa, group("Bad", 4))));
        assertEquals(422, code(rest(post(GROUPS), sa, Map.of("group", Map.of("name", " ")))));
        assertEquals(422, code(rest(post(GROUPS), sa, Map.of("group", Map.of("name", "x" + tag, "mappings",
                List.of(Map.of("provider", "nobody", "name", "g")))))));
        assertEquals(422, code(members(root, "", "nobody" + tag)));

        // Nobody can take the role from themselves
        String second = "pt" + tag;
        userService.createUsers(List.of(new CreateUserDTO(second, "P Second", second + "@t.example", PASSWORD, 1)));
        ok(members(root, "", second));
        String theirs = login(second);
        assertEquals(422, code(rest(delete(GROUPS + "/" + root), theirs, null)));
        assertEquals(3, role(second));
        ok(rest(delete(GROUPS + "/" + root), sa, null));
        assertEquals(1, role(second));
        assertEquals(401, code(rest(get(GROUPS), theirs, null)));
    }

    @Test
    void groupsOfTheProviderAreTakenOver() throws Exception {
        String admins = create("Linked", 2, "/pki-" + tag, "/pki2-" + tag);
        sync(user, false, "/pki-" + tag, "/unknown-" + tag);
        assertEquals(2, role(user));
        assertFalse(groupMapper.exists(new QueryWrapper<UserGroup>().eq("name", "unknown-" + tag)));
        JsonNode m = ok(rest(get(GROUPS + "/" + admins + "/member"), sa, null)).at("/list/0");
        assertFalse(m.get("manual").asBoolean());
        assertEquals(IDP, m.at("/providers/0").asString());
        // Not removable here, but also added by hand they stay when they leave there
        ok(members(admins, "/remove", user));
        assertEquals(2, role(user));
        ok(members(admins, "", user));
        sync(user, false);
        assertEquals(2, role(user));
        ok(members(admins, "/remove", user));
        assertEquals(1, role(user));

        // Through either of two linked groups, exactly as written
        sync(user, false, "/PKI-" + tag);
        assertEquals(1, role(user));
        sync(user, false, "/pki-" + tag, "/pki2-" + tag);
        sync(user, false, "/pki2-" + tag);
        assertEquals(2, role(user));
        ok(rest(put(GROUPS + "/" + admins), sa, group("Linked", 2, "/pki-" + tag)));
        assertEquals(1, role(user), "the link is gone");

        auditRecorder.flush();
        assertTrue(auditLogMapper.selectCount(new QueryWrapper<AuditLog>().eq("target_id", user).eq("action", "GROUP_SYNC")) >= 3);
    }

    @Test
    void addedGroupsGrantNothingAndTakeOverNothing() throws Exception {
        // Somebody at the provider names a group like one that exists here
        String here = create("Root", 3);
        sync(user, true, "/Root " + tag, "dev-" + tag, " ", "x".repeat(300));
        assertEquals(1, role(user));
        assertEquals(0, ok(rest(get(GROUPS + "/" + here + "/member"), sa, null)).get("total").asInt());
        List<String> names = groupService.groupNames(List.of(row(user).getId())).get(row(user).getId());
        assertEquals(List.of("Root " + tag + " (oidc)", "dev-" + tag), names);
        sync(other, true, "dev-" + tag);
        assertEquals(1, groupMapper.selectCount(new QueryWrapper<UserGroup>().eq("name", "dev-" + tag)));

        // Deleted users leave
        ok(rest(delete("/api/v1/superadmin/user/" + other), sa, null));
        assertTrue(groupService.groupNames(List.of(row(other).getId())).isEmpty());

        // The provider is gone: so are its members, the groups stay
        groupService.dropProvider(IDP, true, null);
        assertTrue(groupService.groupNames(List.of(row(user).getId())).isEmpty());
        assertTrue(groupMapper.exists(new QueryWrapper<UserGroup>().eq("name", "dev-" + tag)));
    }

    @Test
    void manySignInsAtOnce() throws Exception {
        create("Busy", 2, "busy-" + tag);
        List<Callable<Object>> jobs = new ArrayList<>();
        for ( int i = 0; i < 24; i++ ) {
            String name = i % 2 == 0 ? user : other;
            jobs.add(() -> {
                sync(name, true, "busy-" + tag, "new-" + tag);
                return null;
            });
        }
        try ( var pool = Executors.newFixedThreadPool(8) ) {
            for ( Future<Object> f : pool.invokeAll(jobs) ) {
                f.get();
            }
        }
        assertEquals(2, role(user));
        assertEquals(2, role(other));
        assertEquals(1, groupMapper.selectCount(new QueryWrapper<UserGroup>().like("name", "new-" + tag)));
    }

    @Test
    void findsTheClaim() {
        Map<String, Object> claims = Map.of("groups", List.of("a", 1, "b", "a"), "realm_access", Map.of("roles", List.of("r")),
                "one", "single", "https://x.example/groups", List.of("url"));
        assertEquals(List.of("a", "b"), GroupService.externalNames(claims, "groups"));
        assertEquals(List.of("r"), GroupService.externalNames(claims, "realm_access.roles"));
        assertEquals(List.of("single"), GroupService.externalNames(claims, "one"));
        assertEquals(List.of("url"), GroupService.externalNames(claims, "https://x.example/groups"));
        assertEquals(List.of(), GroupService.externalNames(claims, "missing.path"));
    }
}
