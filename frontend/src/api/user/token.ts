import type {
  ApiTokenDTO,
  ApiTokenOrderBy,
  ApiTokenPermission,
  ApiTokenScope,
  ApiTokenStatus,
  BaseParams,
  CreatedApiTokenDTO,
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

export interface CreateApiTokenParams extends BaseParams {
  name: string;
  scopes: ApiTokenScope[];
  /** Narrow the scopes; a scope without any keeps all of its permissions */
  permissions?: ApiTokenPermission[];
  /** 0 or undefined: never expires */
  expiresInDays?: number;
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
