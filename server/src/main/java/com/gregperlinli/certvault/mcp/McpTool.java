package com.gregperlinli.certvault.mcp;

import com.gregperlinli.certvault.security.CertVaultPrincipal;
import com.gregperlinli.certvault.security.TokenPermission;

import java.util.Map;

/**
 * A CertVault MCP tool, independent of the protocol generation that serves it
 *
 * @param name        tool name
 * @param title       human readable title
 * @param description what it does, for the model
 * @param permission  token permission needed to see and call it, null when the mcp permission is enough
 * @param kind        what it changes, for the client's confirmation prompt and the rate limits
 * @param input       input JSON Schema
 * @param output      output JSON Schema
 * @param handler     the implementation
 * @author gregPerlinLi
 * @since 2026-12-22
 */
public record McpTool(String name, String title, String description, TokenPermission permission, Kind kind,
                      Map<String, Object> input, Map<String, Object> output, Handler handler) {

    /**
     * What a tool changes
     */
    public enum Kind {
        /** Reads only */
        READ,
        /** Changes data without losing any (a comment, a download link) */
        WRITE,
        /** Issues a certificate: signs with a CA, counted by the issuing rate limit */
        ISSUE,
        /** Replaces a certificate (renewal), counted by the issuing rate limit */
        REPLACE;

        /** Counted by the issuing rate limit */
        public boolean issues() {
            return this == ISSUE || this == REPLACE;
        }
    }

    /**
     * Runs a call. The principal is the API token's; the security context is set as well.
     */
    @FunctionalInterface
    public interface Handler {
        /**
         * @param principal caller
         * @param args      arguments
         * @return the structured result and a short text for the model
         */
        Result call(CertVaultPrincipal principal, Args args) throws Exception;
    }

    /**
     * A successful call
     *
     * @param structured structured content, matching the output schema
     * @param text       short summary for clients that only show text
     */
    public record Result(Map<String, Object> structured, String text) {
    }
}
