import type {
  BaseParams,
  CliRequestDTO,
  IdentityProof,
  PageParams,
  PageVO
} from "@api/types";
import { callRestfulApi } from "@api/index";

const BASE = "/api/v1/user/cli-request";

export interface GetCliRequestsParams extends BaseParams, PageParams {
  /** Only those waiting for an answer; otherwise the others of the last 30 days */
  open: boolean;
}
export const getCliRequests = (params: GetCliRequestsParams) =>
  callRestfulApi<PageVO<CliRequestDTO>>({
    method: "GET",
    baseUrl: BASE,
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

export const countCliRequests = (params: BaseParams = {}) =>
  callRestfulApi<number>({
    method: "GET",
    baseUrl: `${BASE}/count`,
    abort: params.abort
  });

export const getCliRequest = (params: BaseParams & { uuid: string }) =>
  callRestfulApi<CliRequestDTO>({
    method: "GET",
    baseUrl: `${BASE}/{uuid}`,
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });

/** Approving needs the password or a passkey */
export const decideCliRequest = (
  params: BaseParams & IdentityProof & { uuid: string; approve: boolean }
) =>
  callRestfulApi<CliRequestDTO>({
    method: "POST",
    baseUrl: `${BASE}/{uuid}/decision`,
    pathNames: { uuid: params.uuid },
    payload: {
      approve: params.approve,
      password: params.password,
      passkey: params.passkey
    },
    abort: params.abort
  });
