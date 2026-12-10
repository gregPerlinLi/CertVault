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
export type KeyAlgorithm = "RSA" | "EC" | "Ed25519";
export type CertOrderBy =
  "uuid" | "comment" | "owner" | "status" | "notAfter" | "createdAt";
export interface CertFilterParams {
  status?: CertStatusFilter;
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
  comment: string;
  available: boolean;
  notBefore: string;
  notAfter: string;
  createdAt: string;
  modifiedAt: string;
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

export interface ApiTokenDTO {
  uuid: string;
  owner: string;
  name: string;
  tokenPrefix: string;
  scopes: ApiTokenScope[];
  expiresAt: string | null;
  lastUsedAt: string | null;
  createdAt: string;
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

export interface CreatedApiTokenDTO {
  token: string;
  info: ApiTokenDTO;
}
