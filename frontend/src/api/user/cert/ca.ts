import type {
  BaseParams,
  ChainDTO,
  CaFilterParams,
  CaInfoDTO,
  CertOrderBy,
  PageParams,
  PageVO
} from "@api/types";
import { callRestfulApi } from "@api/index";

export const getAllBindedCaInfo = (
  params: BaseParams & PageParams<CertOrderBy> & CaFilterParams = {}
) =>
  callRestfulApi<PageVO<CaInfoDTO>>({
    method: "GET",
    baseUrl: "/api/v1/user/cert/ca",
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

export interface GetCaCertParams extends BaseParams {
  uuid: string;
  isChain?: boolean;
  needRootCa?: boolean;
  /** Root the chain ends at (UUID), default: the usual one */
  anchor?: string;
}
export const getCaCert = (params: GetCaCertParams) =>
  callRestfulApi<string>({
    method: "GET",
    baseUrl: "/api/v1/user/cert/ca/{uuid}/cer",
    pathNames: params,
    searchParams: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

/** Chains that can be exported, one per root */
export const getCaChains = (params: BaseParams & { uuid: string }) =>
  callRestfulApi<ChainDTO[]>({
    method: "GET",
    baseUrl: "/api/v1/user/cert/ca/{uuid}/chains",
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });
