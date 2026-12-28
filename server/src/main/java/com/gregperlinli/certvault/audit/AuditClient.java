package com.gregperlinli.certvault.audit;

/**
 * Client an audited request came from
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
public enum AuditClient {
    /** Browser session */
    WEB,
    /** CertVault CLI session */
    CLI,
    /** API token */
    API,
    /** API token used by an AI client through the MCP endpoint */
    MCP,
    /** No request (scheduled job) */
    SYSTEM
}
