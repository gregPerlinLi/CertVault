package com.gregperlinli.certvault.domain.dto;

import java.time.LocalDateTime;

/**
 * Filters for the audit log
 *
 * @param from     from (inclusive), defaults to 7 days ago
 * @param to       to (exclusive), defaults to now
 * @param actor    actor username (exact)
 * @param category category
 * @param action   action
 * @param risk     risk level
 * @param success  outcome
 * @param ip       IP address (prefix)
 * @param keyword  keyword on target name or id
 * @param client   client: WEB, CLI, API, MCP or SYSTEM
 * @author gregPerlinLi
 * @since 2026-12-11
 */
public record AuditFilter(LocalDateTime from, LocalDateTime to, String actor, String category, String action,
                          String risk, Boolean success, String ip, String keyword, String client) {

    public static final AuditFilter NONE = new AuditFilter(null, null, null, null, null, null, null, null, null, null);

}
