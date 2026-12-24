import type {
  BaseParams,
  ChainDTO,
  CertFilterParams,
  CertInfoDTO,
  CertOrderBy,
  PageParams,
  PageVO,
  ResponseCertDTO,
  RevocationReason
} from "@api/types";
import { callRestfulApi } from "@api/index";

export const getAllSslCertInfo = (
  params: BaseParams & PageParams<CertOrderBy> & CertFilterParams = {}
) =>
  callRestfulApi<PageVO<CertInfoDTO>>({
    method: "GET",
    baseUrl: "/api/v1/user/cert/ssl",
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

export interface GetSslCertParams extends BaseParams {
  uuid: string;
  isChain?: boolean;
  needRootCa?: boolean;
  /** Root the chain ends at (UUID), default: the usual one */
  anchor?: string;
}
export const getSslCert = (params: GetSslCertParams) =>
  callRestfulApi<string>({
    method: "GET",
    baseUrl: "/api/v1/user/cert/ssl/{uuid}/cer",
    pathNames: params,
    searchParams: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

export interface GetSslPrivKeyParams extends BaseParams {
  uuid: string;
  password: string;
}
export const getSslPrivKey = (params: GetSslCertParams) =>
  callRestfulApi<string>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/ssl/{uuid}/privkey",
    pathNames: params,
    payload: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

export interface RequestSslCertParams extends BaseParams {
  caUuid?: string;
  keySize?: number;
  country: string;
  province: string;
  city: string;
  organization: string;
  organizationalUnit: string;
  commonName: string;
  expiry: number;
  comment: string;
  subjectAltNames?: {
    type: string;
    value: string;
  }[];
}
export const requestSslCert = (params: RequestSslCertParams) =>
  callRestfulApi<ResponseCertDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/ssl",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export interface RenewSslCertParams extends BaseParams {
  uuid: string;
  expiry: number;
  /** Revoke the version being replaced (reason: superseded) */
  revokeOld?: boolean;
}
export const renewSslCert = (params: RenewSslCertParams) =>
  callRestfulApi<ResponseCertDTO>({
    method: "PUT",
    baseUrl: "/api/v1/user/cert/ssl/{uuid}",
    pathNames: params,
    payload: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

export interface UpdateSslCertCommentParams extends BaseParams {
  uuid: string;
  comment: string;
}
export const updateSslCertComment = (params: UpdateSslCertCommentParams) =>
  callRestfulApi({
    method: "PATCH",
    baseUrl: "/api/v1/user/cert/ssl/{uuid}/comment",
    pathNames: params,
    payload: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

export interface DeleteSslCertParams extends BaseParams {
  uuid: string;
  /** Also revoke the certificate if it has not expired, with this reason */
  revokeReason?: number;
}
export const deleteSslCert = (params: DeleteSslCertParams) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: "/api/v1/user/cert/ssl/{uuid}",
    pathNames: params,
    searchParams: { revokeReason: params.revokeReason },
    abort: params.abort
  });

export interface RevokeCertParams extends BaseParams {
  uuid: string;
  reason: RevocationReason;
  /** ISO date-time, key compromise only */
  invalidityDate?: string;
  /** Also revoke earlier versions sharing the key */
  allVersions?: boolean;
}
/** Returns the serial numbers newly put on the CRL */
export const revokeSslCert = (params: RevokeCertParams) =>
  callRestfulApi<string[]>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/ssl/{uuid}/revoke",
    pathNames: params,
    payload: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

export interface GetSslProfileParams extends BaseParams {
  uuid: string;
  /** Account password */
  password: string;
  /** Protects the private key; asked for on the device */
  p12Password: string;
  /** Also install the issuing CAs */
  includeChain?: boolean;
}
/** Apple configuration profile (Base64) with the certificate and its private key */
export const getSslProfile = (params: GetSslProfileParams) =>
  callRestfulApi<string>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/ssl/{uuid}/mobileconfig",
    pathNames: params,
    payload: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

/** Chains that can be exported, one per root */
export const getSslChains = (params: BaseParams & { uuid: string }) =>
  callRestfulApi<ChainDTO[]>({
    method: "GET",
    baseUrl: "/api/v1/user/cert/ssl/{uuid}/chains",
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });
