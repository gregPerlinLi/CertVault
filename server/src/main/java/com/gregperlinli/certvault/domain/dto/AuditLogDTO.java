package com.gregperlinli.certvault.domain.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;
import tools.jackson.databind.JsonNode;

import java.time.LocalDateTime;

/**
 * Audit Log DTO
 * <p>
 * In the user view, actions by other users only expose the actor's role.
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Schema(
        name = "Audit Log DTO",
        description = "Audit log entry"
)
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuditLogDTO {

    @Schema(name = "uuid", description = "Entry UUID", requiredMode = Schema.RequiredMode.REQUIRED, type = "string")
    private String uuid;

    @Schema(name = "time", description = "Time", requiredMode = Schema.RequiredMode.REQUIRED, type = "string")
    private LocalDateTime time;

    @Schema(name = "category", description = "Category: AUTH, SSL, CA, USER, SESSION, TOKEN, AUDIT", type = "string")
    private String category;

    @Schema(name = "action", description = "Action", example = "SSL_ISSUE", type = "string")
    private String action;

    @Schema(name = "risk", description = "Risk level: NORMAL, SENSITIVE, HIGH", type = "string")
    private String risk;

    @Schema(name = "success", description = "Whether the action succeeded", type = "boolean")
    private Boolean success;

    @Schema(name = "code", description = "Result code", example = "200", type = "integer")
    private Integer code;

    @Schema(name = "message", description = "Failure reason", type = "string")
    private String message;

    @Schema(name = "actor", description = "Actor username (hidden for other users in the user view)", type = "string")
    private String actor;

    @Schema(name = "actorRole", description = "Actor role (1: user, 2: admin, 3: superadmin)", type = "integer")
    private Integer actorRole;

    @Schema(name = "self", description = "Whether the current user performed the action", type = "boolean")
    private Boolean self;

    @Schema(name = "sessionId", description = "Session UUID", type = "string")
    private String sessionId;

    @Schema(name = "apiTokenUuid", description = "API token UUID", type = "string")
    private String apiTokenUuid;

    @Schema(name = "apiTokenName", description = "API token name", type = "string")
    private String apiTokenName;

    @Schema(name = "client", description = "Client: WEB, CLI, API, MCP, SYSTEM", type = "string")
    private String client;

    @Schema(name = "clientName", description = "MCP client (e.g. Claude Code 2.1), or the User-Agent of API token requests", type = "string")
    private String clientName;

    @Schema(name = "ip", description = "IP address", type = "string")
    private String ip;

    @Schema(name = "userAgent", description = "User agent", type = "string")
    private String userAgent;

    @Schema(name = "targetType", description = "Target type: SSL, CA, USER, SESSION, TOKEN", type = "string")
    private String targetType;

    @Schema(name = "targetId", description = "Target id", type = "string")
    private String targetId;

    @Schema(name = "targetName", description = "Target name snapshot", type = "string")
    private String targetName;

    @Schema(name = "subject", description = "Username of the affected user", type = "string")
    private String subject;

    @Schema(name = "detail", description = "Details", type = "object")
    private JsonNode detail;

}
