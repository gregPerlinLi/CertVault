package com.gregperlinli.certvault.audit;

import java.util.Map;

/**
 * A resolved audit target
 *
 * @param type     target type
 * @param id       target id
 * @param name     display name snapshot
 * @param ownerUid uid of the user owning or being the target
 * @param attrs    extra attributes usable in detail expressions (e.g. the current role)
 * @author gregPerlinLi
 * @since 2026-12-11
 */
public record AuditTarget(AuditTargetType type, String id, String name, Integer ownerUid, Map<String, Object> attrs) {

    public static AuditTarget of(AuditTargetType type, String id) {
        return new AuditTarget(type, id, null, null, Map.of());
    }
}
