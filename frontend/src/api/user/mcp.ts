import type {
  BaseParams,
  McpInfoDTO,
  PrivkeyLinkInfoDTO,
  PrivkeyLinkRedeemedDTO
} from "@api/types";
import { callRestfulApi } from "@api/index";

export const getMcpInfo = (params: BaseParams = {}) =>
  callRestfulApi<McpInfoDTO>({
    method: "GET",
    baseUrl: "/api/v1/user/mcp",
    abort: params.abort
  });

export interface PrivkeyLinkParams extends BaseParams {
  ticket: string;
}
/** What a one-time link unlocks, without using it up */
export const inspectPrivkeyLink = (params: PrivkeyLinkParams) =>
  callRestfulApi<PrivkeyLinkInfoDTO>({
    method: "GET",
    baseUrl: "/api/v1/user/privkey-link/{ticket}",
    pathNames: { ticket: params.ticket },
    abort: params.abort
  });

/** Use the link up and get the private key */
export const redeemPrivkeyLink = (params: PrivkeyLinkParams) =>
  callRestfulApi<PrivkeyLinkRedeemedDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/privkey-link/{ticket}",
    pathNames: { ticket: params.ticket },
    abort: params.abort
  });
