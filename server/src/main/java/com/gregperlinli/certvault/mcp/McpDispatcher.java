package com.gregperlinli.certvault.mcp;

import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.security.TokenPermission;
import io.micrometer.core.instrument.MeterRegistry;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Runs CertVault tools and prompts for both protocol generations: who may see and call what, rate limits,
 * metrics and errors.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
@Component
@Slf4j
public class McpDispatcher {

    static final String METRIC = "certvault.mcp.calls";

    @Resource
    CertVaultTools tools;

    @Resource
    McpRateLimiter rateLimiter;

    @Resource
    ObjectProvider<MeterRegistry> meterRegistry;

    /** Every tool definition, in the legacy schema */
    public List<McpSchema.Tool> definitions() {
        return tools.all().stream().map(McpDispatcher::definition).toList();
    }

    /** Every prompt definition, in the legacy schema */
    public List<McpSchema.Prompt> promptDefinitions() {
        return CertVaultPrompts.all().stream().map(p -> McpSchema.Prompt.builder(p.name()).title(p.title())
                .description(p.description())
                .arguments(p.args().stream().map(a -> McpSchema.PromptArgument.builder(a.name())
                        .description(a.description()).required(a.required()).build()).toList())
                .build()).toList();
    }

    /**
     * Whether the current caller may see a tool
     */
    public boolean visible(String name) {
        CertVaultPrincipal principal = principal();
        return principal != null && find(name).map(t -> allowed(principal, t)).orElse(false);
    }

    /**
     * Call a tool as the current caller
     */
    public McpSchema.CallToolResult call(String name, Map<String, Object> arguments) {
        Optional<McpTool> found = find(name);
        if ( found.isEmpty() ) {
            count(name, "unknown");
            return error("Unknown tool: " + name);
        }
        McpTool tool = found.get();
        CertVaultPrincipal principal = principal();
        if ( principal == null ) {
            count(name, "denied");
            return error("Not authenticated.");
        }
        if ( !allowed(principal, tool) ) {
            count(name, "denied");
            return error("The API token does not have the " + tool.permission().getValue() + " permission"
                    + (tool.permission().scope() == null ? "" : " (" + tool.permission().scope().getValue() + " scope)")
                    + ", which " + name + " needs.");
        }
        if ( tool.kind().issues() ) {
            long wait = rateLimiter.issue(principal.apiTokenUuid());
            if ( wait > 0 ) {
                count(name, "limited");
                return error("Too many certificates issued or renewed through this token; try again in " + wait
                        + " seconds.");
            }
        }
        try {
            McpTool.Result r = tool.handler().call(principal, new Args(arguments));
            count(name, "ok");
            List<McpSchema.Content> content = new ArrayList<>();
            content.add(McpSchema.TextContent.builder(r.text()).build());
            // Clients that ignore structured content still get the data
            content.add(McpSchema.TextContent.builder(McpJson.write(r.structured())).build());
            return McpSchema.CallToolResult.builder().content(content).structuredContent(r.structured())
                    .isError(false).build();
        } catch ( Exception e ) {
            count(name, "error");
            return error(message(name, e));
        }
    }

    /**
     * Render a prompt
     */
    public McpSchema.GetPromptResult prompt(String name, Map<String, Object> arguments) {
        CertVaultPrompts.Prompt prompt = CertVaultPrompts.all().stream().filter(p -> p.name().equals(name)).findFirst()
                .orElseThrow(() -> new McpToolException("Unknown prompt: " + name));
        Map<String, Object> args = arguments == null ? Map.of() : new LinkedHashMap<>(arguments);
        for ( CertVaultPrompts.Arg a : prompt.args() ) {
            if ( a.required() && (args.get(a.name()) == null || args.get(a.name()).toString().isBlank()) ) {
                throw new McpToolException("The argument " + a.name() + " is required.");
            }
        }
        return McpSchema.GetPromptResult.builder(List.of(McpSchema.PromptMessage.builder(McpSchema.Role.USER,
                        McpSchema.TextContent.builder(prompt.render().apply(args)).build()).build()))
                .description(prompt.description()).build();
    }

    static McpSchema.Tool definition(McpTool t) {
        boolean readOnly = t.kind() == McpTool.Kind.READ;
        return McpSchema.Tool.builder(t.name(), t.input())
                .title(t.title())
                .description(t.description())
                .outputSchema(t.output())
                .annotations(McpSchema.ToolAnnotations.builder()
                        .title(t.title())
                        .readOnlyHint(readOnly)
                        // Renewing replaces the current certificate; nothing else overwrites or deletes
                        .destructiveHint(t.kind() == McpTool.Kind.REPLACE)
                        .idempotentHint(readOnly)
                        .openWorldHint(false)
                        .build())
                .build();
    }

    private Optional<McpTool> find(String name) {
        return tools.all().stream().filter(t -> t.name().equals(name)).findFirst();
    }

    private static boolean allowed(CertVaultPrincipal principal, McpTool tool) {
        return tool.permission() == null
                || TokenPermission.allows(principal.scopes(), principal.permissions(), tool.permission());
    }

    private static CertVaultPrincipal principal() {
        try {
            CertVaultPrincipal p = SecurityUtils.currentPrincipal();
            return p.isApiToken() ? p : null;
        } catch ( RuntimeException e ) {
            return null;
        }
    }

    private static String message(String tool, Exception e) {
        // Business exceptions carry messages meant for the caller; anything else stays in the log
        if ( e instanceof McpToolException
                || e.getClass().getPackageName().startsWith("com.gregperlinli.certvault.domain.exception") ) {
            return e.getMessage();
        }
        if ( e instanceof IllegalArgumentException && e.getMessage() != null ) {
            return e.getMessage();
        }
        log.error("MCP tool {} failed: {}", tool, e.getMessage(), e);
        return "The tool failed because of a server error.";
    }

    private static McpSchema.CallToolResult error(String message) {
        return McpSchema.CallToolResult.builder().addTextContent(message).isError(true).build();
    }

    private void count(String tool, String outcome) {
        MeterRegistry registry = meterRegistry.getIfAvailable();
        if ( registry != null ) {
            registry.counter(METRIC, "tool", tool, "outcome", outcome).increment();
        }
    }
}
