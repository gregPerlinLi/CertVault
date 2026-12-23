import type {
  ApiTokenPermission,
  BaseParams,
  OAuthAppDTO,
  OAuthRequestDTO,
  PageVO
} from "@api/types";
import { callRestfulApi } from "@api/index";

export interface OAuthDecision extends BaseParams {
  approve: boolean;
  scopes: ApiTokenPermission[];
}

/** What an application asks for (consent page) */
export const getOAuthRequest = (params: BaseParams & { ticket: string }) =>
  callRestfulApi<OAuthRequestDTO>({
    method: "GET",
    baseUrl: "/api/v1/user/oauth/request/{ticket}",
    pathNames: { ticket: params.ticket },
    abort: params.abort
  });

/** Answer it; returns where the browser goes next */
export const answerOAuthRequest = (
  params: OAuthDecision & { ticket: string }
) =>
  callRestfulApi<{ redirectUrl: string }>({
    method: "POST",
    baseUrl: "/api/v1/user/oauth/request/{ticket}",
    pathNames: { ticket: params.ticket },
    payload: { approve: params.approve, scopes: params.scopes },
    abort: params.abort
  });

/** What a device code shown by the CLI asks for */
export const getDeviceRequest = (params: BaseParams & { code: string }) =>
  callRestfulApi<OAuthRequestDTO>({
    method: "GET",
    baseUrl: "/api/v1/user/oauth/device/{code}",
    pathNames: { code: params.code },
    abort: params.abort
  });

export const answerDeviceRequest = (params: OAuthDecision & { code: string }) =>
  callRestfulApi({
    method: "POST",
    baseUrl: "/api/v1/user/oauth/device/{code}",
    pathNames: { code: params.code },
    payload: { approve: params.approve, scopes: params.scopes },
    abort: params.abort
  });

export interface GetOAuthAppsParams extends BaseParams {
  page?: number;
  limit?: number;
  keyword?: string;
}
export const getOAuthApps = (params: GetOAuthAppsParams = {}) =>
  callRestfulApi<PageVO<OAuthAppDTO>>({
    method: "GET",
    baseUrl: "/api/v1/user/oauth/app",
    searchParams: { page: params.page, limit: params.limit },
    abort: params.abort
  });

export const revokeOAuthApp = (params: BaseParams & { id: string }) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: "/api/v1/user/oauth/app/{id}",
    pathNames: { id: params.id },
    abort: params.abort
  });
