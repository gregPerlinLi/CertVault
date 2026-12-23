import type { BaseParams, OAuthAppDTO, PageVO } from "@api/types";
import type { GetOAuthAppsParams } from "@api/user/oauth";
import { callRestfulApi } from "@api/index";

export const getAllOAuthApps = (params: GetOAuthAppsParams = {}) =>
  callRestfulApi<PageVO<OAuthAppDTO>>({
    method: "GET",
    baseUrl: "/api/v1/superadmin/oauth/app",
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

export const revokeAnyOAuthApp = (params: BaseParams & { id: string }) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: "/api/v1/superadmin/oauth/app/{id}",
    pathNames: { id: params.id },
    abort: params.abort
  });
