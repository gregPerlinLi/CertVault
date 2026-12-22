package com.gregperlinli.certvault.mcp;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.audit.AuditRecorder;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Smoke test of the MCP endpoint with the 2026-07-28 ("modern") protocol: the same tools, filtered the same way,
 * and the client name of each request in the audit log
 *
 * @author gregPerlinLi
 */
@SpringBootTest(properties = {"mcp.enabled=true", "mcp.protocol=modern",
        "mcp.request-state-secret=0123456789abcdef0123456789abcdef"})
@ActiveProfiles("ci")
class McpModernFlowTest extends McpTestSupport {

    private static final String VERSION = "2026-07-28";

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;
    @Resource
    AuditRecorder auditRecorder;
    @Resource
    AuditLogMapper auditLogMapper;

    private int id;

    @BeforeEach
    void setUp() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        users(userService);
    }

    private JsonNode rpc(String bearer, String method, String name, Map<String, Object> params) throws Exception {
        return rpc(bearer, method, name, params, 200);
    }

    private JsonNode rpc(String bearer, String method, String name, Map<String, Object> params, int status) throws Exception {
        Map<String, Object> p = new LinkedHashMap<>(params);
        p.put("_meta", Map.of("io.modelcontextprotocol/protocolVersion", VERSION,
                "io.modelcontextprotocol/clientCapabilities", Map.of(),
                "io.modelcontextprotocol/clientInfo", Map.of("name", "Modern Test Client", "version", "9.1")));
        var req = post("/mcp").contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .header("Authorization", "Bearer " + bearer)
                .header("Mcp-Method", method)
                .header("MCP-Protocol-Version", VERSION)
                .content(MAPPER.writeValueAsString(Map.of("jsonrpc", "2.0", "id", ++id, "method", method, "params", p)));
        if ( name != null ) {
            req.header("Mcp-Name", name);
        }
        MockHttpServletResponse r = mvc.perform(req).andReturn().getResponse();
        assertEquals(status, r.getStatus(), r.getContentAsString());
        return MAPPER.readTree(r.getContentAsString());
    }

    @Test
    void toolsArePerCallerAndAudited() throws Exception {
        String ca = boundCa(user);
        String readOnly = token(user, List.of("read"), List.of("mcp"));
        JsonNode discover = rpc(readOnly, "server/discover", null, Map.of());
        assertEquals("CertVault", discover.at("/result/_meta/io.modelcontextprotocol~1serverInfo/name").asString(),
                discover.toString());

        List<String> names = new ArrayList<>();
        rpc(readOnly, "tools/list", null, Map.of()).at("/result/tools").forEach(t -> names.add(t.get("name").asString()));
        assertTrue(names.contains("list_cas") && !names.contains("issue_ssl_cert"), names.toString());
        JsonNode hidden = rpc(readOnly, "tools/call", "issue_ssl_cert",
                Map.of("name", "issue_ssl_cert", "arguments", Map.of()), 400);
        assertEquals(-32602, hidden.at("/error/code").asInt(), hidden.toString());

        String writer = token(user, List.of("read", "write"), List.of("mcp"));
        JsonNode issued = rpc(writer, "tools/call", "issue_ssl_cert", Map.of("name", "issue_ssl_cert",
                "arguments", Map.of("caUuid", ca, "commonName", "modern.example", "expiry", 7))).get("result");
        assertFalse(issued.get("isError").asBoolean(), issued.toString());
        String uuid = issued.at("/structuredContent/uuid").asString();

        auditRecorder.flush();
        AuditLog entry = auditLogMapper.selectOne(new QueryWrapper<AuditLog>().eq("target_id", uuid)
                .eq("action", "SSL_ISSUE"), false);
        assertEquals("MCP", entry.getClient());
        assertEquals("Modern Test Client 9.1", entry.getClientName());

        List<String> prompts = new ArrayList<>();
        rpc(readOnly, "prompts/list", null, Map.of()).at("/result/prompts").forEach(p -> prompts.add(p.get("name").asString()));
        assertTrue(prompts.contains("expiry_review"), prompts.toString());
    }
}
