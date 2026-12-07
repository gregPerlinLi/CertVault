import type { ApiTokenDTO, BaseParams, PageVO } from "@api/types";
import { callRestfulApi } from "@api/index";

export interface GetAllApiTokensParams extends BaseParams {
  username?: string;
  page?: number;
  limit?: number;
}
export const getAllApiTokens = (params: GetAllApiTokensParams = {}) =>
  callRestfulApi<PageVO<ApiTokenDTO>>({
    method: "GET",
    baseUrl: "/api/v1/superadmin/token",
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

export interface RevokeAnyApiTokenParams extends BaseParams {
  uuid: string;
}
export const revokeAnyApiToken = (params: RevokeAnyApiTokenParams) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: "/api/v1/superadmin/token/{uuid}",
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });
