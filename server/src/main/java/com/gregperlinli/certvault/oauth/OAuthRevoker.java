package com.gregperlinli.certvault.oauth;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.audit.AuditAction;
import com.gregperlinli.certvault.audit.AuditEvent;
import com.gregperlinli.certvault.audit.AuditRecorder;
import com.gregperlinli.certvault.audit.AuditTargetType;
import com.gregperlinli.certvault.domain.entities.OAuthAuthorization;
import com.gregperlinli.certvault.mapper.OAuthAuthorizationMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Ends authorizations; their tokens stop working immediately
 *
 * @author gregPerlinLi
 * @since 2026-12-23
 */
@Component
@Slf4j
public class OAuthRevoker {

    @Resource
    OAuthAuthorizationMapper mapper;

    @Resource
    AuditRecorder auditRecorder;

    /** End an authorization and record it, with the application as the actor's client */
    void revoke(OAuthAuthorization row, String by) {
        if ( row != null && end(row.getId()) ) {
            auditRecorder.record(event(AuditAction.OAUTH_REVOKE, row).detail("by", by));
        }
    }

    /** A used code or refresh token came back: someone else may have it */
    void reused(OAuthAuthorization row, String what) {
        if ( end(row.getId()) ) {
            log.warn("OAuth {} of [{}] for [{}] used again, authorization revoked", what, row.getClientName(), row.getUsername());
            auditRecorder.record(event(AuditAction.OAUTH_REUSE, row).detail("token", what));
        }
    }

    /** End an authorization without an audit entry of its own */
    boolean end(String id) {
        return mapper.update(null, new UpdateWrapper<OAuthAuthorization>().eq("id", id)
                .in("status", OAuthGrantStore.APPROVED, OAuthGrantStore.ACTIVE)
                .set("status", OAuthGrantStore.REVOKED).setSql("version = version + 1")
                .set("expires_at", LocalDateTime.now())) == 1;
    }

    private static AuditEvent event(AuditAction action, OAuthAuthorization row) {
        return AuditEvent.of(action)
                .actor(new AuditEvent.Actor(row.getUid(), row.getUsername(), null, null))
                .target(AuditTargetType.APP, row.getId(), row.getClientName()).subject(row.getUid());
    }
}
