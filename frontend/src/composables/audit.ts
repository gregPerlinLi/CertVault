import type {
  AuditAction,
  AuditCategory,
  AuditClient,
  AuditLogDTO,
  AuditRisk
} from "@api/types";

export const auditCategories: AuditCategory[] = [
  "AUTH",
  "SSL",
  "CA",
  "USER",
  "SESSION",
  "TOKEN",
  "AUDIT",
  "SYSTEM"
];

export const auditRisks: AuditRisk[] = ["NORMAL", "SENSITIVE", "HIGH"];
export const auditClients: AuditClient[] = [
  "WEB",
  "CLI",
  "API",
  "MCP",
  "SYSTEM"
];

export const auditActions: Record<AuditCategory, AuditAction[]> = {
  AUTH: [
    "LOGIN",
    "LOGIN_FAILED",
    "LOGOUT",
    "REFRESH_REUSE",
    "REFRESH_REJECTED"
  ],
  SSL: [
    "SSL_ISSUE",
    "SSL_RENEW",
    "SSL_COMMENT",
    "SSL_DELETE",
    "SSL_REVOKE",
    "SSL_PRIVKEY_EXPORT",
    "SSL_PRIVKEY_LINK",
    "SSL_PRIVKEY_REQUEST",
    "SSL_PRIVKEY_APPROVE",
    "SSL_PRIVKEY_REJECT"
  ],
  CA: [
    "CA_CREATE",
    "CA_RENEW",
    "CA_IMPORT",
    "CA_COMMENT",
    "CA_AVAILABILITY",
    "CA_DELETE",
    "CA_REVOKE",
    "CA_PRIVKEY_EXPORT",
    "CA_BIND",
    "CA_UNBIND",
    "CA_CROSS_SIGN",
    "CA_CROSS_REQUEST",
    "CA_CROSS_APPROVE",
    "CA_CROSS_REJECT",
    "CA_CROSS_CANCEL",
    "CA_CERT_REVOKE",
    "CA_CERT_PUBLISH"
  ],
  USER: [
    "USER_CREATE",
    "USER_UPDATE",
    "USER_PASSWORD_RESET",
    "USER_ROLE_CHANGE",
    "USER_DELETE",
    "GROUP_CREATE",
    "GROUP_UPDATE",
    "GROUP_DELETE",
    "GROUP_MEMBER_ADD",
    "GROUP_MEMBER_REMOVE",
    "GROUP_SYNC",
    "PROFILE_UPDATE",
    "PASSWORD_CHANGE",
    "PASSKEY_ADD",
    "PASSKEY_RENAME",
    "PASSKEY_REMOVE"
  ],
  SESSION: ["SESSION_REVOKE", "SESSION_REVOKE_ALL"],
  TOKEN: [
    "TOKEN_CREATE",
    "TOKEN_UPDATE",
    "TOKEN_ROTATE",
    "TOKEN_REVOKE",
    "OAUTH_AUTHORIZE",
    "OAUTH_DENY",
    "OAUTH_REVOKE",
    "OAUTH_REUSE"
  ],
  AUDIT: ["AUDIT_EXPORT"],
  SYSTEM: [
    "SETTINGS_UPDATE",
    "OIDC_PROVIDER_SAVE",
    "OIDC_PROVIDER_DELETE",
    "ANNOUNCEMENT_SEND",
    "ANNOUNCEMENT_WITHDRAW"
  ]
};

/** Labels and tones shared by the audit views */
export const useAuditFormat = () => {
  const { t } = useI18n();
  const { roleName } = useUserStore();

  const actionLabel = (a: string) => t(`audit.actions.${a}` as MessageKey);
  const categoryLabel = (c: string) => t(`audit.categories.${c}` as MessageKey);
  const riskLabel = (r: string) => t(`audit.riskLevels.${r}` as MessageKey);
  const clientLabel = (c: string) => t(`audit.clients.${c}` as MessageKey);
  const targetTypeLabel = (c: string) =>
    t(`audit.targetTypes.${c}` as MessageKey);
  const riskTone = (r: AuditRisk) =>
    r === "HIGH" ? "danger" : r === "SENSITIVE" ? "warn" : "muted";
  const riskIcon = (r: AuditRisk) =>
    r === "HIGH"
      ? "pi-exclamation-triangle"
      : r === "SENSITIVE"
        ? "pi-exclamation-circle"
        : "pi-circle";

  /** Actor as shown to the viewer: username, "you", or only the role */
  const actorLabel = (e: AuditLogDTO) => {
    if (e.self === true) {
      return t("audit.you");
    }
    if (e.actor) {
      return e.actor;
    }
    const role = roleName(e.actorRole ?? null);
    return role === null ? t("audit.anonymous") : t("audit.someone", { role });
  };

  /** Target as one line: name, falling back to the id */
  const targetLabel = (e: AuditLogDTO) => {
    if (!e.targetType) {
      return null;
    }
    return e.targetName || e.targetId || "—";
  };

  return {
    actionLabel,
    categoryLabel,
    riskLabel,
    clientLabel,
    targetTypeLabel,
    riskTone,
    riskIcon,
    actorLabel,
    targetLabel
  };
};
