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

    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(10_000), r -> {
        Thread thread = new Thread(r, "audit-writer");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.CallerRunsPolicy());

    /**
     * Open windows of merged login failures, keyed by IP and account
     */
    private final Map<String, FailureWindow> failures = new ConcurrentHashMap<>();

    private static final class FailureWindow {
        final String uuid;
        final LocalDateTime opened;
        final Map<String, Object> detail;
        int count = 1;

        FailureWindow(String uuid, LocalDateTime opened, Map<String, Object> detail) {
            this.uuid = uuid;
            this.opened = opened;
            this.detail = detail;
        }
    }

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
        submit(() -> write(entry));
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
     * Record a failed password login. The actor is unknown (only the account that was tried is kept);
     * the account owner, if any, is the subject. Repeated failures for the same account from the same IP
     * within the coalesce window are merged into one entry with a counter.
     *
     * @param account username or email that was tried
     * @param message reason
     */
    public void loginFailed(String account, String message) {
        AuditEvent event;
        AuditLog entry;
        try {
            Integer uid = auditTargets.accountUid(account);
            event = AuditEvent.of(AuditAction.LOGIN_FAILED)
                    .failed(444, message)
                    .target(AuditTargetType.USER, account, null)
                    .subject(uid)
                    .actor(new AuditEvent.Actor(null, account, null, null))
                    .detail("method", "password");
            entry = build(event);
        } catch ( Exception e ) {
            log.error("Failed to build audit entry LOGIN_FAILED: {}", e.getMessage(), e);
            return;
        }
        String key = entry.getIp() + "|" + (account == null ? "" : account.toLowerCase());
        LocalDateTime now = entry.getCreatedAt();
        LocalDateTime windowStart = now.minus(auditProperties.getCoalesceWindow());
        FailureWindow[] merged = new FailureWindow[1];
        failures.compute(key, (k, window) -> {
            if ( window != null && window.opened.isAfter(windowStart) ) {
                window.count++;
                window.detail.put("count", window.count);
                window.detail.put("last", now.toString());
                merged[0] = window;
                return window;
            }
            Map<String, Object> detail = new LinkedHashMap<>(event.getDetail());
            detail.put("count", 1);
            return new FailureWindow(entry.getUuid(), now, detail);
        });
        if ( merged[0] != null ) {
            String detail = detail(merged[0].detail);
            String uuid = merged[0].uuid;
            submit(() -> {
                try {
                    auditStore.updateDetail(uuid, detail);
                } catch ( Exception e ) {
                    log.error("Failed to update audit entry {}: {}", uuid, e.getMessage());
                }
            });
        } else {
            entry.setDetail(detail(failures.get(key).detail));
            submit(() -> write(entry));
        }
        if ( failures.size() > 1000 ) {
            failures.values().removeIf(w -> w.opened.isBefore(windowStart));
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
        entry.setClient(entry.getApiTokenUuid() != null ? AuditClient.API.name()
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
