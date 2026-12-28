package com.gregperlinli.certvault.mcp;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Marks the current request as an MCP call, so audit entries record where it came from.
 * <p>
 * The servlet transports handle each request on its container thread, so a request attribute reaches the services
 * a tool calls.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
public final class McpCall {

    /** Request attribute: name of the MCP client, set for every request to the MCP endpoint */
    public static final String CLIENT_ATTRIBUTE = McpCall.class.getName() + ".client";

    private static final int CLIENT_MAX = 128;

    private McpCall() {
    }

    /**
     * Mark a request as an MCP call
     *
     * @param request request to the MCP endpoint
     * @param client  client name (MCP client info or User-Agent), may be null
     */
    public static void mark(HttpServletRequest request, String client) {
        request.setAttribute(CLIENT_ATTRIBUTE, client == null ? "" : cut(client.strip()));
    }

    /**
     * Use a better client name once the MCP layer knows it (modern clients send their info with each request)
     */
    public static void client(String name) {
        HttpServletRequest request = current();
        if ( request != null && name != null && !name.isBlank() ) {
            request.setAttribute(CLIENT_ATTRIBUTE, cut(name.strip()));
        }
    }

    /**
     * @return whether the current request is an MCP call
     */
    public static boolean active() {
        HttpServletRequest request = current();
        return request != null && request.getAttribute(CLIENT_ATTRIBUTE) != null;
    }

    /**
     * @return client name of the current MCP call, null when unknown or not an MCP call
     */
    public static String clientName() {
        HttpServletRequest request = current();
        Object v = request == null ? null : request.getAttribute(CLIENT_ATTRIBUTE);
        return v == null || v.toString().isEmpty() ? null : v.toString();
    }

    private static String cut(String s) {
        return s.length() <= CLIENT_MAX ? s : s.substring(0, CLIENT_MAX);
    }

    private static HttpServletRequest current() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs
                ? attrs.getRequest() : null;
    }
}
