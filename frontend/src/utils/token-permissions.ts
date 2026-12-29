import type { ApiTokenPermission, ApiTokenScope } from "@api/types";

/** Lowest role able to grant a permission: 1 user, 2 admin, 3 superadmin */
type MinRole = 1 | 2 | 3;

export interface PermissionDef {
  value: ApiTokenPermission;
  scope: ApiTokenScope;
  minRole: MinRole;
  /** Granted only when selected explicitly (private key exports) */
  explicit: boolean;
}

/** Mirrors TokenPermission on the server, in the same order */
export const TOKEN_PERMISSIONS: PermissionDef[] = [
  { value: "profile:read", scope: "read", minRole: 1, explicit: false },
  { value: "ssl:read", scope: "read", minRole: 1, explicit: false },
  { value: "ca:read", scope: "read", minRole: 1, explicit: false },
  { value: "audit:read", scope: "read", minRole: 1, explicit: false },
  { value: "mcp", scope: "read", minRole: 1, explicit: true },
  { value: "ssl:issue", scope: "write", minRole: 1, explicit: false },
  { value: "ssl:renew", scope: "write", minRole: 1, explicit: false },
  { value: "ssl:comment", scope: "write", minRole: 1, explicit: false },
  { value: "ssl:revoke", scope: "write", minRole: 1, explicit: false },
  { value: "ssl:delete", scope: "write", minRole: 1, explicit: false },
  { value: "ssl:privkey", scope: "write", minRole: 1, explicit: true },
  {
    value: "ssl:privkey:unattended",
    scope: "write",
    minRole: 1,
    explicit: true
  },
  { value: "tools", scope: "write", minRole: 1, explicit: false },
  { value: "ca:view", scope: "admin", minRole: 2, explicit: false },
  { value: "ca:manage", scope: "admin", minRole: 2, explicit: false },
  { value: "ca:revoke", scope: "admin", minRole: 2, explicit: false },
  { value: "ca:privkey", scope: "admin", minRole: 2, explicit: true },
  { value: "ca:cross", scope: "admin", minRole: 2, explicit: true },
  { value: "binding", scope: "admin", minRole: 2, explicit: false },
  { value: "users:manage", scope: "admin", minRole: 3, explicit: false },
  { value: "sessions:manage", scope: "admin", minRole: 3, explicit: false },
  { value: "audit:all", scope: "admin", minRole: 3, explicit: false }
];

/** Exports private keys without a password: such tokens must expire, and handing them out needs a confirmation */
export const UNATTENDED: ApiTokenPermission = "ssl:privkey:unattended";
export const UNATTENDED_MAX_DAYS = 365;

/** i18n key suffix of a permission: "ssl:read" -> "ssl_read" */
export const permissionKey = (p: ApiTokenPermission) =>
  p.replace(/:/g, "_") as PermissionKey;

export type PermissionKey =
  | "profile_read"
  | "ssl_read"
  | "ca_read"
  | "audit_read"
  | "mcp"
  | "ssl_issue"
  | "ssl_renew"
  | "ssl_comment"
  | "ssl_revoke"
  | "ssl_delete"
  | "ssl_privkey"
  | "ssl_privkey_unattended"
  | "tools"
  | "ca_view"
  | "ca_manage"
  | "ca_revoke"
  | "ca_privkey"
  | "ca_cross"
  | "binding"
  | "users_manage"
  | "sessions_manage"
  | "audit_all";

/**
 * What a token can do within one scope: everything (no permission narrows it), or the listed ones.
 * Explicit permissions are always listed, they only add.
 */
export const scopeCoverage = (
  scope: ApiTokenScope,
  permissions: ApiTokenPermission[]
) => {
  const inScope = TOKEN_PERMISSIONS.filter((p) => p.scope === scope);
  const narrowing = inScope.filter(
    (p) => !p.explicit && permissions.includes(p.value)
  );
  const explicit = inScope.filter(
    (p) => p.explicit && permissions.includes(p.value)
  );
  return {
    all: narrowing.length === 0,
    granted: narrowing.map((p) => p.value),
    explicit: explicit.map((p) => p.value)
  };
};
