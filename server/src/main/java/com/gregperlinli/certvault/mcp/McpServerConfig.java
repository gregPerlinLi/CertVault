package com.gregperlinli.certvault.mcp;

import io.modelcontextprotocol.modern.McpSchema.CacheScope;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncPrompt;
import io.modelcontextprotocol.modern.server.feature.McpSyncPromptRepository;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import io.modelcontextprotocol.modern.server.feature.McpSyncToolRepository;
import io.modelcontextprotocol.modern.server.feature.PromptsPage;
import io.modelcontextprotocol.modern.server.feature.ToolsPage;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.ai.mcp.customizer.McpServerCustomizer;
import org.springframework.ai.mcp.modern.McpSchemaConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

/**
 * Serves the CertVault tools and prompts with either protocol generation (mcp.protocol): the session-less
 * Streamable HTTP server of the 2025 revisions, or the 2026-07-28 ("modern") server.
 * <p>
 * Each caller only sees the tools its API token may call. The listing depends on the caller, so modern list results
 * are marked private for caches.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Configuration
@ConditionalOnProperty(prefix = "mcp", name = "enabled", havingValue = "true")
public class McpServerConfig {

    /** What an AI has to do when the CLI is missing: it installs nothing without the user's consent */
    static final String CLI_INSTALL = "If cvcli is not installed, never install it on your own: ask the user first, "
            + "say what would be installed and where, and wait for a clear yes. In the same question offer its skill for "
            + "AI agents (`cvcli skill install`). Once they agree, follow https://github.com/gregPerlinLi/CertVaultCLI#install, "
            + "install the skill if they want it, and let the user run `cvcli login` themselves. If they decline, use the "
            + "one-time link or the web UI.";

    static final String INSTRUCTIONS = """
            CertVault issues and manages SSL certificates from private CAs. The tools act as the owner of the API \
            token and only list what the token may do. Private keys are never sent through MCP: when a key is \
            needed on a machine you can run commands on, prefer the CertVault CLI (cvcli) there: \
            `cvcli cert export <uuid> --out <directory>`. The user approves it in the web UI and the key is written \
            to a file, which you must not read. Otherwise give the user the one-time link that issue_ssl_cert or \
            create_privkey_link returns, for them to open while signed in to CertVault. Confirm with the user before \
            issuing or renewing.

            """ + CLI_INSTALL;

    // ---- stateless (2025 revisions) ----

    @Bean
    @ConditionalOnProperty(prefix = "spring.ai.mcp.server", name = "protocol", havingValue = "STATELESS")
    List<McpStatelessServerFeatures.SyncToolSpecification> certVaultStatelessTools(McpDispatcher dispatcher) {
        return dispatcher.definitions().stream().map(tool -> McpStatelessServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((ctx, request) -> dispatcher.call(request.name(), request.arguments()))
                .build()).toList();
    }

    @Bean
    @ConditionalOnProperty(prefix = "spring.ai.mcp.server", name = "protocol", havingValue = "STATELESS")
    List<McpStatelessServerFeatures.SyncPromptSpecification> certVaultStatelessPrompts(McpDispatcher dispatcher) {
        return dispatcher.promptDefinitions().stream().map(prompt -> new McpStatelessServerFeatures.SyncPromptSpecification(
                prompt, (ctx, request) -> dispatcher.prompt(request.name(), request.arguments()))).toList();
    }

    @Bean
    @ConditionalOnProperty(prefix = "spring.ai.mcp.server", name = "protocol", havingValue = "STATELESS")
    McpServerCustomizer<McpServer.StatelessSyncSpecification> certVaultStatelessCustomizer(McpDispatcher dispatcher) {
        return spec -> spec.instructions(INSTRUCTIONS)
                .addToolFilter((ctx, tool) -> dispatcher.visible(tool.name()));
    }

    // ---- modern (2026-07-28) ----

    @Bean
    @ConditionalOnProperty(prefix = "spring.ai.mcp.server", name = "protocol", havingValue = "MODERN")
    McpSyncToolRepository certVaultModernTools(McpDispatcher dispatcher) {
        List<io.modelcontextprotocol.modern.McpSchema.Tool> all = dispatcher.definitions().stream()
                .map(McpSchemaConverter::toModern).toList();
        return new McpSyncToolRepository() {

            @Override
            public ToolsPage list(McpRequestContext ctx, String cursor) {
                return new ToolsPage(all.stream().filter(t -> dispatcher.visible(t.name())).toList(), null, null,
                        CacheScope.PRIVATE);
            }

            @Override
            public McpSyncTool find(McpRequestContext ctx, String name) {
                return all.stream().filter(t -> t.name().equals(name) && dispatcher.visible(name)).findFirst()
                        .map(t -> McpSyncTool.of(t, (c, request) -> {
                            client(c);
                            McpSchema.CallToolResult r = dispatcher.call(request.name(), request.arguments());
                            return McpSyncResponse.result(McpSchemaConverter.toModern(r));
                        }))
                        .orElse(null);
            }
        };
    }

    @Bean
    @ConditionalOnProperty(prefix = "spring.ai.mcp.server", name = "protocol", havingValue = "MODERN")
    McpSyncPromptRepository certVaultModernPrompts(McpDispatcher dispatcher) {
        List<io.modelcontextprotocol.modern.McpSchema.Prompt> all = dispatcher.promptDefinitions().stream()
                .map(McpSchemaConverter::toModern).toList();
        return new McpSyncPromptRepository() {

            @Override
            public PromptsPage list(McpRequestContext ctx, String cursor) {
                return new PromptsPage(all, null, null, CacheScope.PUBLIC);
            }

            @Override
            public McpSyncPrompt find(McpRequestContext ctx, String name) {
                return all.stream().filter(p -> p.name().equals(name)).findFirst()
                        .map(p -> McpSyncPrompt.of(p, (c, request) -> McpSyncResponse.result(McpSchemaConverter
                                .toModern(dispatcher.prompt(request.name(), arguments(request.arguments()))))))
                        .orElse(null);
            }
        };
    }

    @Bean
    @ConditionalOnProperty(prefix = "spring.ai.mcp.server", name = "protocol", havingValue = "MODERN")
    McpServerCustomizer<io.modelcontextprotocol.modern.server.McpServer.Builder> certVaultModernCustomizer() {
        return builder -> builder.instructions(INSTRUCTIONS);
    }

    /** Modern clients send their name with every request: prefer it to the User-Agent in audit entries */
    private static void client(McpRequestContext ctx) {
        var info = ctx.clientInfo();
        if ( info != null && info.name() != null ) {
            McpCall.client(info.version() == null ? info.name() : info.name() + " " + info.version());
        }
    }

    private static Map<String, Object> arguments(Map<String, ?> args) {
        return args == null ? Map.of() : Map.copyOf(args.entrySet().stream()
                .filter(e -> e.getValue() != null)
                .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, e -> (Object) e.getValue())));
    }
}
