package com.gregperlinli.certvault.oauth;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * The OAuth server is off by default
 *
 * @author gregPerlinLi
 */
@SpringBootTest
@ActiveProfiles("ci")
class OAuthDisabledTest {

    @Resource
    WebApplicationContext context;

    @Test
    void endpointsAreAbsent() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for ( String path : new String[]{"/.well-known/oauth-protected-resource/mcp", "/.well-known/oauth-protected-resource/api",
                "/.well-known/oauth-authorization-server"} ) {
            assertEquals(404, mvc.perform(get(path)).andReturn().getResponse().getStatus(), path);
        }
        assertEquals(404, mvc.perform(post("/oauth/register").content("{}")).andReturn().getResponse().getStatus());
    }
}
