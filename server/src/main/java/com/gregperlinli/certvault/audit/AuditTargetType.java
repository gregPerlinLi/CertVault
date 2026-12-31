package com.gregperlinli.certvault.audit;

/**
 * Type of the object an audited action is performed on
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
public enum AuditTargetType {
    /** SSL certificate, id is the certificate UUID */
    SSL,
    /** CA certificate, id is the CA UUID */
    CA,
    /** User account, id is the username */
    USER,
    /** Login session, id is the session UUID */
    SESSION,
    /** API token, id is the token UUID */
    TOKEN,
    /** Authorized OAuth application, id is the authorization id */
    APP,
    /** User group, id is the group UUID */
    GROUP,
    /** No target */
    NONE
}
