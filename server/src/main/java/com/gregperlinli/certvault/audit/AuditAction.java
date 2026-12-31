package com.gregperlinli.certvault.audit;

import lombok.Getter;

import static com.gregperlinli.certvault.audit.AuditCategory.*;
import static com.gregperlinli.certvault.audit.AuditRisk.*;

/**
 * Audited actions with their category and risk level
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
@Getter
public enum AuditAction {

    // Authentication
    LOGIN(AUTH, NORMAL),
    LOGIN_FAILED(AUTH, SENSITIVE),
    LOGOUT(AUTH, NORMAL),
    REFRESH_REUSE(AUTH, SENSITIVE),
    REFRESH_REJECTED(AUTH, SENSITIVE),

    // SSL certificates
    SSL_ISSUE(SSL, NORMAL),
    SSL_RENEW(SSL, NORMAL),
    SSL_COMMENT(SSL, NORMAL),
    SSL_DELETE(SSL, SENSITIVE),
    SSL_REVOKE(SSL, SENSITIVE),
    SSL_PRIVKEY_EXPORT(SSL, HIGH),
    /** A one-time private key download link was handed out (MCP) */
    SSL_PRIVKEY_LINK(SSL, SENSITIVE),
    /** The CLI asked for a private key; the collection is an SSL_PRIVKEY_EXPORT */
    SSL_PRIVKEY_REQUEST(SSL, SENSITIVE),
    SSL_PRIVKEY_APPROVE(SSL, HIGH),
    SSL_PRIVKEY_REJECT(SSL, NORMAL),

    // CA certificates
    CA_CREATE(CA, NORMAL),
    CA_RENEW(CA, NORMAL),
    CA_IMPORT(CA, HIGH),
    CA_COMMENT(CA, NORMAL),
    CA_AVAILABILITY(CA, SENSITIVE),
    CA_DELETE(CA, SENSITIVE),
    CA_REVOKE(CA, HIGH),
    CA_PRIVKEY_EXPORT(CA, HIGH),
    CA_BIND(CA, NORMAL),
    CA_UNBIND(CA, SENSITIVE),
    CA_CROSS_SIGN(CA, HIGH),
    CA_CROSS_REQUEST(CA, NORMAL),
    CA_CROSS_APPROVE(CA, HIGH),
    CA_CROSS_REJECT(CA, NORMAL),
    CA_CROSS_CANCEL(CA, NORMAL),
    /** One cross certificate, the CA itself keeps working */
    CA_CERT_REVOKE(CA, HIGH),
    CA_CERT_PUBLISH(CA, SENSITIVE),

    // Users
    USER_CREATE(USER, NORMAL),
    USER_UPDATE(USER, NORMAL),
    USER_PASSWORD_RESET(USER, HIGH),
    USER_ROLE_CHANGE(USER, HIGH),
    USER_DELETE(USER, HIGH),
    GROUP_CREATE(USER, HIGH),
    GROUP_UPDATE(USER, HIGH),
    GROUP_DELETE(USER, HIGH),
    GROUP_MEMBER_ADD(USER, HIGH),
    GROUP_MEMBER_REMOVE(USER, SENSITIVE),
    /** Memberships taken over from a sign-in provider */
    GROUP_SYNC(USER, NORMAL),
    PROFILE_UPDATE(USER, NORMAL),
    PASSWORD_CHANGE(USER, SENSITIVE),
    PASSKEY_ADD(USER, SENSITIVE),
    PASSKEY_RENAME(USER, NORMAL),
    PASSKEY_REMOVE(USER, SENSITIVE),

    // Sessions
    SESSION_REVOKE(SESSION, SENSITIVE),
    SESSION_REVOKE_ALL(SESSION, SENSITIVE),

    // API tokens
    TOKEN_CREATE(TOKEN, SENSITIVE),
    TOKEN_UPDATE(TOKEN, SENSITIVE),
    TOKEN_ROTATE(TOKEN, SENSITIVE),
    TOKEN_REVOKE(TOKEN, SENSITIVE),

    // OAuth applications
    OAUTH_AUTHORIZE(TOKEN, SENSITIVE),
    OAUTH_DENY(TOKEN, NORMAL),
    OAUTH_REVOKE(TOKEN, SENSITIVE),
    /** A used code or replaced refresh token was presented again: the authorization was revoked */
    OAUTH_REUSE(TOKEN, HIGH),

    // Audit log itself
    AUDIT_EXPORT(AUDIT, HIGH),

    // System settings
    SETTINGS_UPDATE(SYSTEM, HIGH),
    OIDC_PROVIDER_SAVE(SYSTEM, HIGH),
    OIDC_PROVIDER_DELETE(SYSTEM, HIGH),
    ANNOUNCEMENT_SEND(SYSTEM, NORMAL),
    ANNOUNCEMENT_WITHDRAW(SYSTEM, NORMAL);

    private final AuditCategory category;

    private final AuditRisk risk;

    AuditAction(AuditCategory category, AuditRisk risk) {
        this.category = category;
        this.risk = risk;
    }
}
