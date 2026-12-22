package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.annotation.InsufficientPrivilegesApiResponse;
import com.gregperlinli.certvault.annotation.NoDataListApiResponse;
import com.gregperlinli.certvault.annotation.NoValidSessionApiResponse;
import com.gregperlinli.certvault.annotation.SuccessApiResponse;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.config.properties.AuditProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.AuditFilter;
import com.gregperlinli.certvault.domain.dto.AuditLogDTO;
import com.gregperlinli.certvault.domain.dto.PageDTO;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import com.gregperlinli.certvault.security.SecurityUtils;
import com.gregperlinli.certvault.service.interfaces.IAuditLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * Audit log API
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Tag(name = "Audit", description = "Operation audit log")
@NoValidSessionApiResponse
@RequestMapping("/api/v1")
@RestController
@Slf4j
public class AuditController {

    private static final JsonMapper JSON = JsonMapper.builder()
            .addModule(com.gregperlinli.certvault.config.JacksonConfig.certVaultModule())
            .build();

    @Resource
    IAuditLogService auditLogService;

    @Resource
    AuditRecorder auditRecorder;

    @Resource
    AuditProperties auditProperties;

    /**
     * Query the audit log
     */
    @Operation(
            summary = "Get audit log",
            description = "Query the audit log of all users. The time range defaults to the last 7 days."
    )
    @InsufficientPrivilegesApiResponse
    @NoDataListApiResponse
    @SuccessApiResponse
    @PreAuthorize("hasRole('SUPERADMIN')")
    @GetMapping(value = "/superadmin/audit")
    public ResultVO<PageDTO<AuditLogDTO>> getAuditLogs(@Parameter(description = "From (ISO date-time or epoch millis)") @RequestParam(value = "from", required = false) String from,
                                                       @Parameter(description = "To (ISO date-time or epoch millis)") @RequestParam(value = "to", required = false) String to,
                                                       @Parameter(description = "Actor username") @RequestParam(value = "actor", required = false) String actor,
                                                       @Parameter(description = "Category") @RequestParam(value = "category", required = false) String category,
                                                       @Parameter(description = "Action") @RequestParam(value = "action", required = false) String action,
                                                       @Parameter(description = "Risk level") @RequestParam(value = "risk", required = false) String risk,
                                                       @Parameter(description = "Outcome") @RequestParam(value = "success", required = false) Boolean success,
                                                       @Parameter(description = "IP address prefix") @RequestParam(value = "ip", required = false) String ip,
                                                       @Parameter(description = "Target name or id") @RequestParam(value = "keyword", required = false) String keyword,
                                                       @Parameter(description = "Client: WEB, CLI, API, MCP, SYSTEM") @RequestParam(value = "client", required = false) String client,
                                                       @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                       @RequestParam(value = "limit", defaultValue = "20") Integer limit,
                                                       @Parameter(description = "time or actor") @RequestParam(value = "orderBy", required = false) String orderBy,
                                                       @RequestParam(value = "isAsc", required = false, defaultValue = "false") Boolean isAsc) {
        AuditFilter filter = new AuditFilter(time(from), time(to), actor, category, action, risk, success, ip, keyword, client);
        PageDTO<AuditLogDTO> result = auditLogService.getAuditLogs(filter, page, limit, isAsc, orderBy);
        if ( result.getList() == null ) {
            return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
    }

    /**
     * Export the audit log
     */
    @Operation(
            summary = "Export audit log",
            description = "Download matching audit entries (newest first) as CSV or JSON. The export itself is audited."
    )
    @InsufficientPrivilegesApiResponse
    @PreAuthorize("hasRole('SUPERADMIN')")
    @GetMapping(value = "/superadmin/audit/export")
    public void exportAuditLogs(@RequestParam(value = "format", defaultValue = "csv") String format,
                                @RequestParam(value = "from", required = false) String from,
                                @RequestParam(value = "to", required = false) String to,
                                @RequestParam(value = "actor", required = false) String actor,
                                @RequestParam(value = "category", required = false) String category,
                                @RequestParam(value = "action", required = false) String action,
                                @RequestParam(value = "risk", required = false) String risk,
                                @RequestParam(value = "success", required = false) Boolean success,
                                @RequestParam(value = "ip", required = false) String ip,
                                @RequestParam(value = "keyword", required = false) String keyword,
                                @RequestParam(value = "client", required = false) String client,
                                HttpServletResponse response) throws IOException {
        boolean csv = !"json".equalsIgnoreCase(format);
        AuditFilter filter = new AuditFilter(time(from), time(to), actor, category, action, risk, success, ip, keyword, client);
        int max = auditProperties.getExportLimit();
        long total = auditLogService.count(filter);

        AuditEvent event = AuditEvent.of(AuditAction.AUDIT_EXPORT)
                .detail("format", csv ? "csv" : "json")
                .detail("rows", Math.min(total, max))
                .detail("truncated", total > max ? true : null)
                .detail("filter", describe(filter));
        try {
            auditRecorder.recordRequired(event);
        } catch ( Exception e ) {
            log.error("Refusing audit export: the export could not be audited: {}", e.getMessage(), e);
            writeError(response);
            return;
        }

        String name = "certvault-audit-" + LocalDate.now() + (csv ? ".csv" : ".json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(csv ? "text/csv;charset=UTF-8" : MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"");
        response.setHeader("X-Total-Count", String.valueOf(total));
        try ( Writer writer = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8) ) {
            if ( csv ) {
                writer.write('\uFEFF');
                writer.write(String.join(",", CSV_HEADER));
                writer.write("\r\n");
            } else {
                writer.write("[");
            }
            boolean[] first = {true};
            auditLogService.export(filter, max, entry -> {
                try {
                    if ( csv ) {
                        writer.write(csvRow(entry));
                        writer.write("\r\n");
                    } else {
                        if ( !first[0] ) {
                            writer.write(",");
                        }
                        writer.write("\n");
                        writer.write(JSON.writeValueAsString(entry));
                    }
                    first[0] = false;
                } catch ( IOException e ) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            if ( !csv ) {
                writer.write("\n]\n");
            }
        }
    }

    /**
     * Query the current user's audit log
     */
    @Operation(
            summary = "Get own audit log",
            description = "Actions by the current user and actions by others on the user's account and resources. " +
                    "Other actors are shown by role only. The time range defaults to the last 7 days."
    )
    @NoDataListApiResponse
    @SuccessApiResponse
    @PreAuthorize("hasAnyRole('USER', 'ADMIN', 'SUPERADMIN')")
    @GetMapping(value = "/user/audit")
    public ResultVO<PageDTO<AuditLogDTO>> getOwnAuditLogs(@RequestParam(value = "from", required = false) String from,
                                                          @RequestParam(value = "to", required = false) String to,
                                                          @RequestParam(value = "category", required = false) String category,
                                                          @RequestParam(value = "action", required = false) String action,
                                                          @RequestParam(value = "risk", required = false) String risk,
                                                          @RequestParam(value = "success", required = false) Boolean success,
                                                          @RequestParam(value = "keyword", required = false) String keyword,
                                                          @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                          @RequestParam(value = "limit", defaultValue = "20") Integer limit) {
        AuditFilter filter = new AuditFilter(time(from), time(to), null, category, action, risk, success, null, keyword, null);
        PageDTO<AuditLogDTO> result = auditLogService.getUserAuditLogs(SecurityUtils.currentUsername(), filter, page, limit);
        if ( result.getList() == null ) {
            return new ResultVO<>(ResultStatusCodeConstant.NOT_FIND.getResultCode(), "No data", result);
        }
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", result);
    }

    private static final List<String> CSV_HEADER = List.of("time", "uuid", "category", "action", "risk", "success",
            "code", "message", "actor", "actorRole", "client", "clientName", "ip", "sessionId", "apiTokenName", "apiTokenUuid",
            "targetType", "targetId", "targetName", "subject", "userAgent", "detail");

    private static String csvRow(AuditLogDTO e) {
        return String.join(",",
                csv(e.getTime() == null ? null : e.getTime().atZone(ZoneId.systemDefault()).toOffsetDateTime()
                        .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)),
                csv(e.getUuid()), csv(e.getCategory()), csv(e.getAction()), csv(e.getRisk()),
                csv(e.getSuccess()), csv(e.getCode()), csv(e.getMessage()), csv(e.getActor()), csv(e.getActorRole()),
                csv(e.getClient()), csv(e.getClientName()), csv(e.getIp()), csv(e.getSessionId()), csv(e.getApiTokenName()),
                csv(e.getApiTokenUuid()), csv(e.getTargetType()), csv(e.getTargetId()), csv(e.getTargetName()),
                csv(e.getSubject()), csv(e.getUserAgent()), csv(e.getDetail() == null ? null : e.getDetail().toString()));
    }

    /**
     * Quote a CSV value; values that a spreadsheet would run as a formula are prefixed with a quote
     */
    static String csv(Object value) {
        if ( value == null ) {
            return "";
        }
        String s = value.toString();
        if ( !s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 ) {
            s = "'" + s;
        }
        if ( s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") || s.contains("'") ) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static java.util.Map<String, Object> describe(AuditFilter f) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        if ( f.from() != null ) m.put("from", f.from().toString());
        if ( f.to() != null ) m.put("to", f.to().toString());
        if ( f.actor() != null ) m.put("actor", f.actor());
        if ( f.category() != null ) m.put("category", f.category());
        if ( f.action() != null ) m.put("action", f.action());
        if ( f.risk() != null ) m.put("risk", f.risk());
        if ( f.success() != null ) m.put("success", f.success());
        if ( f.ip() != null ) m.put("ip", f.ip());
        if ( f.keyword() != null ) m.put("keyword", f.keyword());
        return m;
    }

    private static void writeError(HttpServletResponse response) throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(JSON.writeValueAsString(new ResultVO<Void>(
                ResultStatusCodeConstant.SERVER_ERROR.getResultCode(),
                "The export was refused because it could not be audited.")));
    }

    /**
     * Parse an ISO date-time (with or without offset), an ISO date or epoch milliseconds
     */
    static LocalDateTime time(String value) {
        if ( value == null || value.isBlank() ) {
            return null;
        }
        String v = value.trim();
        try {
            if ( v.chars().allMatch(Character::isDigit) ) {
                return LocalDateTime.ofInstant(Instant.ofEpochMilli(Long.parseLong(v)), ZoneId.systemDefault());
            }
            if ( v.length() == 10 ) {
                return LocalDate.parse(v).atStartOfDay();
            }
            try {
                return OffsetDateTime.parse(v).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            } catch ( DateTimeParseException e ) {
                return LocalDateTime.parse(v);
            }
        } catch ( Exception e ) {
            throw new ParamValidateException(ResultStatusCodeConstant.PARAM_VALIDATE_EXCEPTION.getResultCode(),
                    "Invalid time: " + value);
        }
    }
}
