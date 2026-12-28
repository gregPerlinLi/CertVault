import type {
  ApiTokenDTO,
  ApiTokenOrderBy,
  ApiTokenPermission,
  ApiTokenScope,
  ApiTokenStatus,
  BaseParams,
  CreatedApiTokenDTO,
  IdentityProof,
  PageParams,
  PageVO
} from "@api/types";
import { callRestfulApi } from "@api/index";

export interface GetApiTokensParams
  extends BaseParams, PageParams<ApiTokenOrderBy> {
  status?: ApiTokenStatus;
}
export const getApiTokens = (params: GetApiTokensParams = {}) =>
  callRestfulApi<PageVO<ApiTokenDTO>>({
    method: "GET",
    baseUrl: "/api/v1/user/token",
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

export interface CreateApiTokenParams extends BaseParams, IdentityProof {
  name: string;
  scopes: ApiTokenScope[];
  /** Narrow the scopes; a scope without any keeps all of its permissions */
  permissions?: ApiTokenPermission[];
  /** 0 or undefined: never expires */
  expiresInDays?: number;
  /** Exact expiry (ISO 8601); takes precedence over expiresInDays */
  expiresAt?: string;
}
export const createApiToken = (params: CreateApiTokenParams) =>
  callRestfulApi<CreatedApiTokenDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/token",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export interface RevokeApiTokenParams extends BaseParams {
  uuid: string;
}
export const revokeApiToken = (params: RevokeApiTokenParams) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: "/api/v1/user/token/{uuid}",
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });

export interface UpdateApiTokenParams extends BaseParams, IdentityProof {
  uuid: string;
  name?: string;
  /** Replaced together with permissions */
  scopes?: ApiTokenScope[];
  permissions?: ApiTokenPermission[];
  expiresAt?: string;
  /** 0: never expires */
  expiresInDays?: number;
}
/** Changes a token; its value stays the same */
export const updateApiToken = (params: UpdateApiTokenParams) =>
  callRestfulApi<ApiTokenDTO>({
    method: "PATCH",
    baseUrl: "/api/v1/user/token/{uuid}",
    pathNames: { uuid: params.uuid },
    payload: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

export interface RotateApiTokenParams extends BaseParams, IdentityProof {
  uuid: string;
  /** Omit both to reset the expiry to the token's lifetime */
  expiresAt?: string;
  expiresInDays?: number;
}
/** Replaces the token value; the old one stops working at once */
export const rotateApiToken = (params: RotateApiTokenParams) =>
  callRestfulApi<CreatedApiTokenDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/token/{uuid}/rotate",
    pathNames: { uuid: params.uuid },
    payload: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });
