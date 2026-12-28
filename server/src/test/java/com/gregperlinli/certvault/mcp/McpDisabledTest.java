package com.gregperlinli.certvault.mcp;

import com.gregperlinli.certvault.service.interfaces.IUserService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * MCP is off by default: the endpoint does not exist, whatever the token
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class McpDisabledTest extends McpTestSupport {

    @Resource
    WebApplicationContext context;
    @Resource
    IUserService userService;

    @Test
    void endpointIsAbsent() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        users(userService);
        String t = token(user, List.of("read"), List.of("mcp"));
        assertEquals(404, mvc.perform(post("/mcp").header("Authorization", "Bearer " + t)
                .contentType(MediaType.APPLICATION_JSON).content("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"))
                .andReturn().getResponse().getStatus());
    }
}
