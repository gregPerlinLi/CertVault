package com.gregperlinli.certvault.audit;

import lombok.Getter;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An audit event being built. The actor and request context are filled in by {@link AuditRecorder}
 * unless they are set explicitly (e.g. during login, before a security context exists).
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Getter
public class AuditEvent {

    private final AuditAction action;

    private boolean success = true;

    private Integer code = 200;

    private String message;

    private AuditTargetType targetType = AuditTargetType.NONE;

    private String targetId;

    private String targetName;

    private Integer subjectUid;

    private final Map<String, Object> detail = new LinkedHashMap<>();

    /** Explicit actor, null to take it from the security context */
    private Actor actor;

    /**
     * Explicit actor
     *
     * @param uid       user id, null when unknown (e.g. failed login for a missing account)
     * @param username  username snapshot
     * @param role      role snapshot
     * @param sessionId session UUID
     */
    public record Actor(Integer uid, String username, Integer role, String sessionId) {
    }

    private AuditEvent(AuditAction action) {
        this.action = action;
    }

    public static AuditEvent of(AuditAction action) {
        return new AuditEvent(action);
    }

    public AuditEvent failed(Integer code, String message) {
        this.success = false;
        this.code = code;
        this.message = message;
        return this;
    }

    public AuditEvent outcome(boolean success, Integer code, String message) {
        this.success = success;
        this.code = code;
        this.message = success ? null : message;
        return this;
    }

    public AuditEvent target(AuditTargetType type, String id, String name) {
        this.targetType = type;
        this.targetId = id;
        this.targetName = name;
        return this;
    }

    public AuditEvent target(AuditTarget target) {
        if ( target == null ) {
            return this;
        }
        target(target.type(), target.id(), target.name());
        if ( subjectUid == null ) {
            subjectUid = target.ownerUid();
        }
        return this;
    }

    public AuditEvent subject(Integer uid) {
        this.subjectUid = uid;
        return this;
    }

    public AuditEvent detail(String key, Object value) {
        if ( value != null ) {
            detail.put(key, value);
        }
        return this;
    }

    public AuditEvent actor(Actor actor) {
        this.actor = actor;
        return this;
    }
}
