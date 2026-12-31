/* Wrapper */
export interface AbortOption {
  timeout?: number;
  signal?: AbortSignal;
}

export interface RestfulApiOption {
  method: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  baseUrl: string;
  pathNames?: Record<string, any>;
  searchParams?: Record<string, any>;
  payload?: any;
  abort?: AbortOption;
}

/* Parameters */
export interface BaseParams {
  abort?: AbortOption;
}

export interface PageParams<T extends string | undefined = undefined> {
  page?: number;
  limit?: number;
  keyword?: string;
  isAsc?: boolean;
  orderBy?: T;
}

export type CertStatusFilter = "pending" | "active" | "expiring" | "expired";
/** "due": expires within 90 days or expired in the last 30, for the expiry runway */
export type KeyAlgorithm = "RSA" | "EC" | "Ed25519";
export type CertOrderBy =
  "uuid" | "comment" | "owner" | "status" | "notAfter" | "createdAt";
export interface CertFilterParams {
  status?: CertStatusFilter | "due";
  algorithm?: KeyAlgorithm;
}
export interface CaFilterParams extends CertFilterParams {
  type?: "root" | "intermediate";
  available?: boolean;
}
export type UsrOrderBy = "username" | "displayName" | "email" | "role";
export interface UsrFilterParams {
  role?: 1 | 2 | 3;
}
export type ApiTokenStatus = "active" | "expired" | "revoked";
export type ApiTokenOrderBy =
  | "name"
  | "owner"
  | "prefix"
  | "scopes"
  | "status"
  | "expiresAt"
  | "lastUsedAt"
  | "createdAt";

/* Auxlilliary */
export interface PageVO<T> {
  total: number;
  list: T[] | null;
}

export interface ResultVO<T = null> {
  code: number;
  msg: string;
  timestamp: string;
  data: T | null;
}

/* Data */
export interface CaInfoDTO {
  uuid: string;
  algorithm: string;
  keySize: number;
  owner: string;
  parentCa: string | null;
  allowSubCa: boolean | null;
  /** Imported, and its issuer is not on this platform: it cannot be renewed here */
  externalIssuer: boolean;
  comment: string;
  available: boolean;
  notBefore: string;
  notAfter: string;
  createdAt: string;
  modifiedAt: string;
  /** Revocation of the current version; null when not revoked */
  revokedAt?: string | null;
  /** RFC 5280 CRLReason code */
  revocationReason?: number | null;
}

export interface X509NameAttribute {
  oid: string;
  /** Short name such as CN, null when unknown */
  key: string | null;
  value: string;
}

export interface X509ExtensionValue {
  /** dns | ip | email | uri | dirName | rid | otherName | keyUsage | eku | ca | pathLen | keyId | serial | ocsp | caIssuers | access | policy | cps | notice | permitted | excluded | ctPoison | text | hex */
  kind: string;
  value: string | null;
  oid: string | null;
}

export interface X509Extension {
  oid: string;
  /** Stable code such as subjectAltName, null when unknown */
  key: string | null;
  critical: boolean;
  values: X509ExtensionValue[];
}

export interface CertDetailDTO {
  version: number;
  /** Uppercase hex */
  serialNumber: string;
  subject: X509NameAttribute[];
  issuer: X509NameAttribute[];
  notBefore: string;
  notAfter: string;
  signatureAlgorithm: { oid: string; name: string | null };
  /** Uppercase hex */
  signature: string;
  publicKey: {
    algorithm: string | null;
    oid: string;
    size: number | null;
    curve: string | null;
    exponent: string | null;
    /** RSA modulus or raw key bytes, uppercase hex */
    value: string;
    /** DER SubjectPublicKeyInfo, Base64 */
    encoded: string;
  };
  fingerprints: { sha256: string; sha1: string };
  extensions: X509Extension[];
}

export interface CertInfoDTO {
  uuid: string;
  algorithm: string;
  keySize: number;
  caUuid: string;
  owner: string;
  comment: string;
  notBefore: string;
  notAfter: string;
  createAt: string;
  modifiedAt: string;
  /** Revocation of the current version; null when not revoked */
  revokedAt?: string | null;
  /** RFC 5280 CRLReason code */
  revocationReason?: number | null;
}

export interface LoginRecordDTO {
  uuid: string;
  username: string;
  ipAddress: string;
  region: string;
  province: string;
  city: string;
  browser: string;
  os: string;
  platform: string;
  loginTime: string;
  isOnline: boolean;
  isCurrentSession: boolean;
}

export interface OidcProviderDTO {
  provider: string;
  displayName: string;
  logo: string;
}

export interface UserProfileDTO {
  username: string;
  displayName: string;
  email: string;
  role: 1 | 2 | 3;
  isPasswordInitialized: boolean;
  /** False after the user changed the address, until a superadmin confirms it */
  emailConfirmed: boolean;
  /** `role` is the one in effect, which a group can raise */
  ownRole: 1 | 2 | 3;
  /** Null where they are not looked up */
  groups: string[] | null;
}

/** A group of a sign-in provider, exactly as it sends it */
export interface ExternalGroup {
  provider: string;
  name: string;
}

export interface GroupDraft {
  name: string;
  description: string | null;
  /** Granted to every member */
  role: 2 | 3 | null;
  /** Their members join when they sign in */
  mappings: ExternalGroup[];
}

export interface GroupDTO extends GroupDraft {
  uuid: string;
  members: number;
  createdAt: string;
}

export interface GroupMemberDTO {
  username: string;
  displayName: string;
  email: string;
  /** In effect */
  role: 1 | 2 | 3;
  /** Added here */
  manual: boolean;
  /** Sign-in providers the membership comes from */
  providers: string[];
}

export interface PasskeyDTO {
  uuid: string;
  name: string;
  credentialId: string;
  /** Where it is stored, when known */
  provider?: string | null;
  synced: boolean;
  createdAt: string;
  lastUsedAt?: string | null;
}

/** Confirms a sensitive operation: the account password, or the answer of a passkey */
export interface IdentityProof {
  password?: string;
  passkey?: AuthenticationResponseJSON;
}

export interface ResponseCaDTO {
  uuid: string;
  algorithm: string;
  keySize: number;
  privkey: string | null;
  cert: string;
  notBefore: string;
  notAfter: string;
  comment: string;
}

export interface ResponseCertDTO {
  uuid: string;
  algorithm: string;
  keySize: number;
  privkey: string | null;
  cert: string;
  caUuid: string;
  notBefore: string;
  notAfter: string;
  comment: string;
}

export type ApiTokenScope = "read" | "write" | "admin";

/** Fine-grained API token permissions under a scope (see utils/token-permissions) */
export type ApiTokenPermission =
  | "profile:read"
  | "ssl:read"
  | "ca:read"
  | "audit:read"
  | "mcp"
  | "ssl:issue"
  | "ssl:renew"
  | "ssl:comment"
  | "ssl:revoke"
  | "ssl:delete"
  | "ssl:privkey"
  | "ssl:privkey:unattended"
  | "tools"
  | "ca:view"
  | "ca:manage"
  | "ca:revoke"
  | "ca:privkey"
  | "ca:cross"
  | "binding"
  | "users:manage"
  | "sessions:manage"
  | "audit:all";

export interface ApiTokenDTO {
  uuid: string;
  owner: string;
  name: string;
  tokenPrefix: string;
  scopes: ApiTokenScope[];
  /** Empty: the scopes alone decide */
  permissions: ApiTokenPermission[];
  expiresAt: string | null;
  lastUsedAt: string | null;
  createdAt: string;
  /** Last rotation of the value, null when never rotated */
  rotatedAt: string | null;
  revoked: boolean;
}

export interface CertPrivkeyDTO {
  cert: string;
  privkey: string | null;
}

export interface PrivkeyDetailDTO {
  /** RSA, EC, Ed25519, Ed448, X25519, X448 or the algorithm name */
  algorithm: string;
  oid: string;
  size: number | null;
  curve: string | null;
  curveOid: string | null;
  /** Structure of the input */
  format: "PKCS#8" | "PKCS#1" | "SEC1";
  /** PEM label, null for DER input */
  pemType: string | null;
  publicKeyEmbedded: boolean;
  /** null when there is nothing to check */
  consistent: boolean | null;
  /** Uppercase hex values in key order */
  params: { key: string; value: string }[];
  publicKey: CertDetailDTO["publicKey"];
  fingerprints: { sha256: string; pin: string; keyId: string };
  /** PKCS#8 DER, Base64 */
  encoded: string;
}

export type CliRequestStatus =
  "PENDING" | "APPROVED" | "REJECTED" | "COLLECTED" | "CANCELLED" | "EXPIRED";

/** A private key export the CLI asked for */
export interface CliRequestDTO {
  uuid: string;
  status: CliRequestStatus;
  /** Also shown by the CLI */
  code: string;
  /** Only the uuid is left of deleted ones */
  certificates: {
    uuid: string;
    comment: string | null;
    algorithm: string | null;
    keySize: number | null;
    notAfter: string | null;
  }[];
  /** Host name and version are what the CLI says */
  hostName: string | null;
  clientVersion: string | null;
  requestIp: string | null;
  signIn: "TOKEN" | "OAUTH";
  signInName: string | null;
  createdAt: string;
  expiresAt: string;
  decidedAt: string | null;
  collectedAt: string | null;
}

export type MessageCategory =
  "REQUEST" | "EXPIRY" | "ACCOUNT" | "CA" | "ANNOUNCEMENT";
export type MessageKind =
  | "CLI_REQUEST"
  | "CROSS_REQUEST"
  | "CROSS_APPROVED"
  | "CROSS_REJECTED"
  | "SSL_EXPIRING"
  | "CA_EXPIRING"
  | "TOKEN_EXPIRING"
  | "PASSWORD_CHANGED"
  | "PASSWORD_RESET"
  | "PASSKEY_ADDED"
  | "PASSKEY_REMOVED"
  | "ROLE_CHANGED"
  | "APP_AUTHORIZED"
  | "SESSION_REUSED"
  | "APP_REUSED"
  | "CA_BOUND"
  | "CA_UNBOUND"
  | "CA_DISABLED"
  | "CA_ENABLED"
  | "CA_REVOKED"
  | "ANNOUNCEMENT";

export interface MessageDTO {
  uuid: string;
  kind: MessageKind;
  category: MessageCategory;
  /** Request, certificate, CA, token or announcement it is about */
  refId: string | null;
  /** Values for the text; which ones depends on the kind */
  data: {
    name?: string;
    names?: string[];
    host?: string | null;
    code?: string;
    subject?: string;
    issuer?: string;
    days?: number;
    note?: string;
    withdrawn?: boolean;
    /** Days before the expiry, 0 once expired */
    step?: number;
    until?: string;
    /** Who did it, when it was not the user */
    by?: string;
    ip?: string;
    passkeys?: boolean;
    from?: number;
    to?: number;
    title?: string;
    body?: string;
  };
  /** Of the request it is about, as it is now */
  status: CliRequestStatus | CrossRequestStatus | null;
  createdAt: string;
  read: boolean;
}

export interface CreatedApiTokenDTO {
  token: string;
  info: ApiTokenDTO;
}

export interface SystemSettingDTO {
  key: string;
  group: "branding" | "session" | "passkey" | "ai" | "pki" | "audit";
  type: "BOOLEAN" | "INTEGER" | "DURATION" | "TEXT" | "LIST" | "IMAGE";
  /** Environment variable it takes precedence over */
  env: string;
  value: string;
  /** From the environment, or built in */
  defaultValue: string;
  overridden: boolean;
  /** Numbers, or seconds of a duration */
  min?: number | null;
  max?: number | null;
  updatedBy?: string | null;
  updatedAt?: string | null;
}

/** Values of a sign-in provider that can be edited */
export interface OidcProviderDraft {
  name: string;
  /** https address or data URL */
  logo: string;
  enabled: boolean;
  clientId: string;
  /** Left out to keep the current one */
  clientSecret?: string;
  /** Comma separated */
  scopes: string;
  authMethod: string;
  issuer: string;
  authorizationUri: string;
  tokenUri: string;
  userInfoUri: string;
  jwkSetUri: string;
  userNameAttribute: string;
  /** Take over the groups of users when they sign in */
  groupSync: boolean;
  groupClaim: string;
  /** Also add groups that are not linked to one here */
  groupAutoCreate: boolean;
}

export interface OidcProviderSettingDTO extends Omit<
  OidcProviderDraft,
  "clientSecret"
> {
  id: string;
  /** REPLACED: configured in the environment, but changed here */
  source: "ENVIRONMENT" | "WEB" | "REPLACED";
  hasSecret: boolean;
  /** To be registered at the provider */
  redirectUri: string;
  /** Why it cannot be used although it is enabled */
  problem?: string | null;
  linkedUsers: number;
  updatedBy?: string | null;
  updatedAt?: string | null;
}

export interface OidcDiscoveryDTO {
  issuer: string;
  authorizationUri: string;
  tokenUri: string;
  userInfoUri: string;
  jwkSetUri: string;
  authMethod: string;
}

export type AuditCategory =
  "AUTH" | "SSL" | "CA" | "USER" | "SESSION" | "TOKEN" | "AUDIT" | "SYSTEM";
export type AuditRisk = "NORMAL" | "SENSITIVE" | "HIGH";
export type AuditClient = "WEB" | "CLI" | "API" | "MCP" | "SYSTEM";
export type AuditTargetType =
  "SSL" | "CA" | "USER" | "SESSION" | "TOKEN" | "APP" | "GROUP";
export type AuditAction =
  | "LOGIN"
  | "LOGIN_FAILED"
  | "LOGOUT"
  | "REFRESH_REUSE"
  | "REFRESH_REJECTED"
  | "SSL_ISSUE"
  | "SSL_RENEW"
  | "SSL_COMMENT"
  | "SSL_DELETE"
  | "SSL_REVOKE"
  | "SSL_PRIVKEY_EXPORT"
  | "SSL_PRIVKEY_LINK"
  | "SSL_PRIVKEY_REQUEST"
  | "SSL_PRIVKEY_APPROVE"
  | "SSL_PRIVKEY_REJECT"
  | "CA_CREATE"
  | "CA_RENEW"
  | "CA_IMPORT"
  | "CA_COMMENT"
  | "CA_AVAILABILITY"
  | "CA_DELETE"
  | "CA_REVOKE"
  | "CA_PRIVKEY_EXPORT"
  | "CA_BIND"
  | "CA_UNBIND"
  | "CA_CROSS_SIGN"
  | "CA_CROSS_REQUEST"
  | "CA_CROSS_APPROVE"
  | "CA_CROSS_REJECT"
  | "CA_CROSS_CANCEL"
  | "CA_CERT_REVOKE"
  | "CA_CERT_PUBLISH"
  | "USER_CREATE"
  | "USER_UPDATE"
  | "USER_PASSWORD_RESET"
  | "USER_ROLE_CHANGE"
  | "USER_DELETE"
  | "GROUP_CREATE"
  | "GROUP_UPDATE"
  | "GROUP_DELETE"
  | "GROUP_MEMBER_ADD"
  | "GROUP_MEMBER_REMOVE"
  | "GROUP_SYNC"
  | "PROFILE_UPDATE"
  | "PASSWORD_CHANGE"
  | "PASSKEY_ADD"
  | "PASSKEY_RENAME"
  | "PASSKEY_REMOVE"
  | "SESSION_REVOKE"
  | "SESSION_REVOKE_ALL"
  | "TOKEN_CREATE"
  | "TOKEN_UPDATE"
  | "TOKEN_ROTATE"
  | "TOKEN_REVOKE"
  | "OAUTH_AUTHORIZE"
  | "OAUTH_DENY"
  | "OAUTH_REVOKE"
  | "OAUTH_REUSE"
  | "AUDIT_EXPORT"
  | "SETTINGS_UPDATE"
  | "OIDC_PROVIDER_SAVE"
  | "OIDC_PROVIDER_DELETE"
  | "ANNOUNCEMENT_SEND"
  | "ANNOUNCEMENT_WITHDRAW";

export interface AuditLogDTO {
  uuid: string;
  time: string;
  category: AuditCategory;
  action: AuditAction;
  risk: AuditRisk;
  success: boolean;
  code?: number;
  message?: string;
  /** Hidden for other actors in the user view */
  actor?: string;
  actorRole?: number;
  /** User view only */
  self?: boolean;
  sessionId?: string;
  apiTokenUuid?: string;
  apiTokenName?: string;
  client?: AuditClient;
  /** MCP client (e.g. "Claude Code 2.1"), or the User-Agent of API token requests */
  clientName?: string;
  ip?: string;
  userAgent?: string;
  targetType?: AuditTargetType;
  targetId?: string;
  targetName?: string;
  subject?: string;
  detail?: Record<string, unknown>;
}

export interface CertChainItem {
  /** Position in the input, 0-based; null when taken from the trust store */
  inputIndex: number | null;
  /**
   * INPUT; TRUST_STORE / PLATFORM: completed from the system trust store / this platform's CAs;
   * TRUST_STORE_MATCH / PLATFORM_MATCH: supplied and also found there
   */
  source:
    | "INPUT"
    | "TRUST_STORE"
    | "TRUST_STORE_MATCH"
    | "PLATFORM"
    | "PLATFORM_MATCH";
  /** Set when the certificate is a CA on this platform; details only when accessible */
  platformCa?: {
    accessible: boolean;
    uuid?: string | null;
    comment?: string | null;
    available?: boolean | null;
  } | null;
  ca: boolean;
  selfSigned: boolean;
  /** null when the issuer is not in the input */
  signatureValid: boolean | null;
  details: CertDetailDTO;
}
export interface CertChainDTO {
  status: "COMPLETE" | "INCOMPLETE" | "BROKEN";
  /** The root is in the server's system trust store */
  rootTrusted: boolean;
  /** The root is a CA on this platform */
  rootPlatform: boolean;
  duplicates: number;
  /** Leaf first, root last */
  chain: CertChainItem[];
  unrelated: CertChainItem[];
  /** Further complete chains, each ending at another root (cross-signing) */
  alternatives: CertChainDTO[];
}

export interface Pkcs12DTO {
  /** Protected and no password given */
  passwordRequired: boolean;
  /** The password does not open the file */
  wrongPassword: boolean;
  macAlgorithm?: string | null;
  macIterations?: number | null;
  encryption: string[];
  /** RC2, RC4, 3DES or SHA-1 protection */
  legacy: boolean;
  chain?: CertChainDTO | null;
  certificateNames: (string | null)[];
  keys: {
    friendlyName?: string | null;
    /** inputIndex of the certificate with the matching public key */
    certificateIndex?: number | null;
    details: PrivkeyDetailDTO;
  }[];
}

export interface InspectResultDTO {
  type: "CERTIFICATE" | "CHAIN" | "PRIVATE_KEY" | "PKCS12";
  certificate?: CertDetailDTO | null;
  chain?: CertChainDTO | null;
  privateKey?: PrivkeyDetailDTO | null;
  pkcs12?: Pkcs12DTO | null;
}

/** RFC 5280 CRLReason codes offered in the UI */
export type RevocationReason = 0 | 1 | 2 | 3 | 4 | 5 | 9;

/** How AI clients connect (GET /api/v1/user/mcp) */
export interface McpInfoDTO {
  enabled: boolean;
  protocol: "stateless" | "modern";
  /** Absolute when the server knows its base URL, else a path */
  url: string;
  privkeyLinkMinutes: number;
  /** Clients can sign in with OAuth instead of an API token */
  oauth: boolean;
}

/** What a one-time private key link unlocks */
export interface PrivkeyLinkInfoDTO {
  certUuid: string;
  comment: string;
  algorithm: string;
  keySize: number;
  notAfter: string;
  expiresAt: string;
}

export interface PrivkeyLinkRedeemedDTO {
  certUuid: string;
  /** Base64 of the PEM private key */
  privkey: string;
}

/** An authorization request waiting for the user */
export interface OAuthRequestDTO {
  /** Chosen by the application itself, not verified */
  clientName: string;
  /** The CertVault CLI */
  official: boolean;
  /** Host that vouches for the client's metadata, when it has any */
  clientHost: string | null;
  redirectUri: string | null;
  redirectHost: string | null;
  /** The answer goes to a program on this computer */
  local: boolean;
  device: boolean;
  resource: string;
  scopes: ApiTokenPermission[];
  requestIp: string | null;
  createdAt: string;
  expiresAt: string;
}

export interface OAuthAppDTO {
  id: string;
  clientName: string;
  official: boolean;
  clientHost: string | null;
  owner: string;
  resource: string;
  scopes: ApiTokenPermission[];
  requestIp: string | null;
  authorizedAt: string;
  lastUsedAt: string | null;
  expiresAt: string;
}

/** A CA as shown to admins who may not own it */
export interface CaRefDTO {
  uuid: string;
  comment: string;
  owner: string;
  algorithm: string;
  notBefore: string;
  notAfter: string;
  root: boolean;
  allowSubCa: boolean;
  available: boolean;
  mine: boolean;
}

/** What a cross-signing would do */
export interface CrossPreviewDTO {
  subject: CaRefDTO;
  issuer: CaRefDTO;
  /** Owner to ask first, null when the user may sign at once */
  approver: string | null;
  /** Name of the root devices already have to trust */
  issuerRoot: string;
  notAfter: string;
  pathLen: number;
  subCas: number;
  certs: number;
  /** A valid cross certificate exists: signing replaces it */
  renewable: boolean;
  appleUnsupported: boolean;
}

export type CaCertKind = "SELF" | "PARENT" | "EXTERNAL" | "CROSS";
export interface CaCertInfoDTO {
  uuid: string;
  caUuid: string;
  caName: string | null;
  issuerUuid: string | null;
  issuerName: string | null;
  kind: CaCertKind;
  serial: string;
  fingerprint: string;
  notBefore: string;
  notAfter: string;
  current: boolean;
  /** Used in exported chains (cross certificates) */
  published: boolean;
  revokedAt: string | null;
  revocationReason: number | null;
  /** Base64 of PEM */
  cert: string;
}
export interface CaCertificatesDTO {
  certificates: CaCertInfoDTO[];
  /** Cross certificates it signed for other CAs */
  signed: CaCertInfoDTO[];
}

export type CrossRequestStatus =
  "PENDING" | "APPROVED" | "REJECTED" | "CANCELLED" | "USED" | "EXPIRED";
export interface CrossRequestDTO {
  uuid: string;
  subject: CaRefDTO | null;
  issuer: CaRefDTO | null;
  expiry: number;
  renewal: boolean;
  note: string | null;
  status: CrossRequestStatus;
  requestedBy: string;
  createdAt: string;
  expiresAt: string;
  decidedBy: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
  canDecide: boolean;
  canSign: boolean;
  canCancel: boolean;
}

/** A chain that can be exported, ending at one root */
export interface ChainDTO {
  anchor: string;
  anchorName: string;
  cas: string[];
  cross: boolean;
  /** Exported when no anchor is given */
  usual: boolean;
  notAfter: string;
}

/** A cross-signing in use */
export interface CrossLinkDTO {
  certificate: CaCertInfoDTO;
  subject: CaRefDTO;
  issuer: CaRefDTO;
}
