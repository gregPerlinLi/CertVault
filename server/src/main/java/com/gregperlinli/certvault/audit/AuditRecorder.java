package com.gregperlinli.certvault.audit;

import com.gregperlinli.certvault.config.properties.AuditProperties;
import com.gregperlinli.certvault.domain.entities.AuditLog;
import com.gregperlinli.certvault.security.CertVaultPrincipal;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

/**
 * Records audit entries.
 * <p>
 * The entry is built on the calling thread (actor and request context) and written by a single
 * background thread, which keeps entries in order. When the queue is full the caller writes the
 * entry itself. A failed write is logged and never fails the business operation, except for
 * {@link #recordRequired(AuditEvent)}.
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Component
@Slf4j
public class AuditRecorder {

    private static final Logger STDOUT = LoggerFactory.getLogger("AUDIT");

    private static final JsonMapper JSON = JsonMapper.shared();

    private static final int DETAIL_MAX = 2000;

    @Resource
    AuditStore auditStore;

    @Resource
    AuditTargets auditTargets;

    @Resource
    AuditProperties auditProperties;

    @Resource
    com.gregperlinli.certvault.message.MessageFeed messageFeed;

    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(10_000), r -> {
        Thread thread = new Thread(r, "audit-writer");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.CallerRunsPolicy());

    /**
     * Record an entry asynchronously
     *
     * @param event event
     */
    public void record(AuditEvent event) {
        AuditLog entry;
        try {
            entry = build(event);
        } catch ( Exception e ) {
            log.error("Failed to build audit entry {}: {}", event.getAction(), e.getMessage(), e);
            return;
        }
        submit(() -> {
            write(entry);
            messageFeed.accept(event, entry);
        });
    }

    /**
     * Record an entry synchronously
     *
     * @param event event
     * @throws RuntimeException when the entry could not be stored
     */
    public void recordRequired(AuditEvent event) {
        AuditLog entry = build(event);
        auditStore.insert(entry);
        stdout(entry);
    }

    /**
     * Record a failed login. The actor is unknown (only the account that was tried is kept);
     * the account owner, if any, is the subject. Repeated failures for the same account from the same IP
     * within the coalesce window are merged into one entry with a counter.
     *
     * @param account username or email that was tried
     * @param message reason
     * @param method  password or passkey
     */
    public void loginFailed(String account, String message, String method) {
        AuditEvent event;
        AuditLog entry;
        try {
            Integer uid = auditTargets.accountUid(account);
            event = AuditEvent.of(AuditAction.LOGIN_FAILED)
                    .failed(444, message)
                    .target(AuditTargetType.USER, account, null)
                    .subject(uid)
                    .actor(new AuditEvent.Actor(null, account, null, null))
                    .detail("method", method);
            entry = build(event);
        } catch ( Exception e ) {
            log.error("Failed to build audit entry LOGIN_FAILED: {}", e.getMessage(), e);
            return;
        }
        String key = entry.getIp() + "|" + (account == null ? "" : account.toLowerCase());
        LocalDateTime now = entry.getCreatedAt();
        Map<String, Object> base = new LinkedHashMap<>(event.getDetail());
        // Runs on the single writer thread, so merging is serial within this replica; the open window is
        // looked up in the database, so failures spread across replicas merge into the same entry.
        submit(() -> mergeLoginFailure(key, entry, base, now));
    }

    private void mergeLoginFailure(String key, AuditLog entry, Map<String, Object> base, LocalDateTime now) {
        try {
            LocalDateTime windowStart = now.minus(auditProperties.getCoalesceWindow());
            // The database is the only source of truth: another replica may have counted in the meantime
            AuditLog open = auditStore.openLoginFailure(entry.getIp(), entry.getTargetId(), windowStart);
            if ( open != null ) {
                Map<String, Object> detail = parseDetail(open.getDetail());
                int count = detail.get("count") instanceof Number n ? n.intValue() : 1;
                detail.put("count", count + 1);
                detail.put("last", now.toString());
                auditStore.updateDetail(open.getUuid(), detail(detail));
            } else {
                base.put("count", 1);
                entry.setDetail(detail(base));
                write(entry);
            }
        } catch ( Exception e ) {
            log.error("Failed to record login failure {}: {}", key, e.getMessage(), e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseDetail(String json) {
        if ( json == null || json.isBlank() ) {
            return new LinkedHashMap<>();
        }
        try {
            return new LinkedHashMap<>(JSON.readValue(json, Map.class));
        } catch ( Exception e ) {
            return new LinkedHashMap<>();
        }
    }

    /**
     * Wait until all queued entries are written (tests and shutdown)
     */
    public void flush() {
        try {
            writer.submit(() -> { }).get(10, TimeUnit.SECONDS);
        } catch ( Exception e ) {
            log.warn("Audit flush interrupted: {}", e.getMessage());
        }
    }

    @PreDestroy
    public void shutdown() throws InterruptedException {
        writer.shutdown();
        writer.awaitTermination(10, TimeUnit.SECONDS);
    }

    private void submit(Runnable task) {
        try {
            writer.execute(task);
        } catch ( RejectedExecutionException e ) {
            task.run();
        }
    }

    private void write(AuditLog entry) {
        try {
            auditStore.insert(entry);
        } catch ( Exception e ) {
            log.error("Failed to write audit entry {} ({}): {}", entry.getAction(), entry.getUuid(), e.getMessage());
        }
        stdout(entry);
    }

    private void stdout(AuditLog entry) {
        if ( !auditProperties.isStdout() ) {
            return;
        }
        try {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("type", "audit");
            line.put("time", entry.getCreatedAt().atZone(ZoneId.systemDefault()).toOffsetDateTime().toString());
            line.put("uuid", entry.getUuid());
            line.put("category", entry.getCategory());
            line.put("action", entry.getAction());
            line.put("risk", entry.getRisk());
            line.put("success", entry.getSuccess());
            line.put("code", entry.getCode());
            line.put("message", entry.getMessage());
            line.put("actor", entry.getActorUsername());
            line.put("actorRole", entry.getActorRole());
            line.put("session", entry.getSessionId());
            line.put("apiToken", entry.getApiTokenUuid());
            line.put("client", entry.getClient());
            line.put("clientName", entry.getClientName());
            line.put("ip", entry.getIp());
            line.put("targetType", entry.getTargetType());
            line.put("targetId", entry.getTargetId());
            line.put("targetName", entry.getTargetName());
            line.put("detail", entry.getDetail() == null ? null : JSON.readTree(entry.getDetail()));
            line.values().removeIf(java.util.Objects::isNull);
            STDOUT.info(JSON.writeValueAsString(line));
        } catch ( Exception e ) {
            log.warn("Failed to print audit entry: {}", e.getMessage());
        }
    }

    /**
     * Build the stored entry: actor from the event or the security context, request metadata
     * from the current request.
     */
    AuditLog build(AuditEvent event) {
        AuditLog entry = new AuditLog();
        entry.setUuid(UUID.randomUUID().toString());
        entry.setCreatedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS));
        entry.setCategory(event.getAction().getCategory().name());
        entry.setAction(event.getAction().name());
        entry.setRisk(event.getAction().getRisk().name());
        entry.setSuccess(event.isSuccess());
        entry.setCode(event.getCode());
        entry.setMessage(cut(event.getMessage(), 255));

        AuditEvent.Actor actor = event.getActor();
        CertVaultPrincipal principal = currentPrincipal();
        if ( actor != null ) {
            entry.setActorUid(actor.uid());
            entry.setActorUsername(cut(actor.username(), 100));
            entry.setActorRole(actor.role());
            entry.setSessionId(actor.sessionId());
        } else if ( principal != null ) {
            entry.setActorUid(principal.uid());
            entry.setActorUsername(principal.username());
            entry.setActorRole(principal.role());
            entry.setSessionId(principal.sessionId());
            if ( principal.isApiToken() ) {
                entry.setApiTokenUuid(principal.apiTokenUuid());
                entry.setApiTokenName(cut(auditTargets.tokenName(principal.apiTokenUuid()), 100));
            }
        }

        HttpServletRequest request = currentRequest();
        String userAgent = request == null ? null : request.getHeader(HttpHeaders.USER_AGENT);
        if ( request != null ) {
            entry.setIp(request.getRemoteAddr());
            entry.setUserAgent(cut(userAgent, 500));
        }
        boolean mcp = com.gregperlinli.certvault.mcp.McpCall.active();
        CertVaultPrincipal.OAuthApp app = actor == null && principal != null ? principal.oauth() : null;
        if ( app != null ) {
            entry.setClientName(cut(app.clientName(), 128));
        } else if ( mcp ) {
            entry.setClientName(com.gregperlinli.certvault.mcp.McpCall.clientName());
        } else if ( entry.getApiTokenUuid() != null ) {
            entry.setClientName(cut(userAgent, 128));
        }
        entry.setClient(mcp ? AuditClient.MCP.name()
                : entry.getApiTokenUuid() != null ? AuditClient.API.name()
                : app != null ? AuditClient.CLI.name()
                : request == null ? AuditClient.SYSTEM.name()
                : userAgent != null && userAgent.contains("CertVaultCLI") ? AuditClient.CLI.name()
                : AuditClient.WEB.name());

        if ( event.getTargetType() != AuditTargetType.NONE ) {
            entry.setTargetType(event.getTargetType().name());
            entry.setTargetId(cut(event.getTargetId(), 100));
            entry.setTargetName(cut(event.getTargetName(), 255));
        }
        entry.setSubjectUid(event.getSubjectUid());
        entry.setDetail(event.getDetail().isEmpty() ? null : detail(event.getDetail()));
        return entry;
    }

    /**
     * Serialize the detail, shortening long values to fit the column
     */
    static String detail(Map<String, Object> detail) {
        String json = JSON.writeValueAsString(detail);
        if ( json.length() <= DETAIL_MAX ) {
            return json;
        }
        Map<String, Object> shortened = new LinkedHashMap<>();
        detail.forEach((k, v) -> {
            String s = v instanceof String str ? str : JSON.writeValueAsString(v);
            shortened.put(k, s.length() > 200 ? s.substring(0, 200) + "…" : v);
        });
        shortened.put("truncated", true);
        json = JSON.writeValueAsString(shortened);
        return json.length() <= DETAIL_MAX ? json : "{\"truncated\":true}";
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private static CertVaultPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof CertVaultPrincipal p ? p : null;
    }

    private static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs
                ? attrs.getRequest() : null;
    }
}
