package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.config.properties.McpProperties;
import com.gregperlinli.certvault.config.properties.PkiProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.mcp.McpEndpointFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * How AI clients connect to this server, for the setup panel of the web UI
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Tag(name = "MCP", description = "Model Context Protocol endpoint for AI clients")
@NoValidSessionApiResponse
@RequestMapping("/api/v1/user")
@RestController
public class McpInfoController {

    @Resource
    McpProperties mcpProperties;

    @Resource
    PkiProperties pkiProperties;

    @Resource
    com.gregperlinli.certvault.oauth.OAuthResources oauthResources;

    /**
     * @param enabled           whether the MCP endpoint is served
     * @param protocol          stateless (2025 revisions) or modern (2026-07-28)
     * @param url               endpoint URL, relative when SERVER_BASE_URL is not set
     * @param privkeyLinkMinutes lifetime of one-time private key links
     * @param oauth             whether clients can sign in with OAuth instead of an API token
     */
    public record McpInfo(boolean enabled, String protocol, String url, long privkeyLinkMinutes, boolean oauth) {
    }

    @Operation(summary = "MCP Endpoint", description = "Whether AI clients can connect, and where")
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @GetMapping(value = "/mcp")
    public ResultVO<McpInfo> info() {
        String base = pkiProperties.getServerBaseUrl() == null ? "" : pkiProperties.getServerBaseUrl().replaceAll("/+$", "");
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success",
                new McpInfo(mcpProperties.isEnabled(), mcpProperties.getProtocol(), base + McpEndpointFilter.PATH,
                        mcpProperties.getPrivkeyLinkTtl().toMinutes(), oauthResources.mcpAvailable()));
    }
}
