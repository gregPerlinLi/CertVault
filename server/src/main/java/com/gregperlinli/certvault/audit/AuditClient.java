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
    /** No request (scheduled job) */
    SYSTEM
}
