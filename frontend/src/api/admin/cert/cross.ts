import type {
  BaseParams,
  CaCertificatesDTO,
  CaCertInfoDTO,
  CaRefDTO,
  CrossLinkDTO,
  CrossPreviewDTO,
  CrossRequestDTO,
  PageVO,
  RevocationReason,
  IdentityProof
} from "@api/types";
import { callRestfulApi } from "@api/index";

const BASE = "/api/v1/admin/cert";

/** The issuer signs the subject: devices trusting the issuer then trust the subject */
export interface CrossSpec {
  subjectUuid: string;
  issuerUuid: string;
  /** Days */
  expiry: number;
  renewal?: boolean;
}

export const getCrossCandidates = (
  params: BaseParams & { keyword?: string; limit?: number } = {}
) =>
  callRestfulApi<PageVO<CaRefDTO>>({
    method: "GET",
    baseUrl: `${BASE}/cross/candidate`,
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

/** Cross-signings in use that involve the user's CAs */
export const getCrossLinks = (params: BaseParams = {}) =>
  callRestfulApi<CrossLinkDTO[]>({
    method: "GET",
    baseUrl: `${BASE}/cross`,
    abort: params.abort
  });

export const previewCross = (params: BaseParams & CrossSpec) =>
  callRestfulApi<CrossPreviewDTO>({
    method: "POST",
    baseUrl: `${BASE}/cross/preview`,
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export const signCross = (params: BaseParams & CrossSpec & IdentityProof) =>
  callRestfulApi<CaCertInfoDTO>({
    method: "POST",
    baseUrl: `${BASE}/cross`,
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export const requestCross = (
  params: BaseParams & CrossSpec & { note?: string }
) =>
  callRestfulApi<CrossRequestDTO>({
    method: "POST",
    baseUrl: `${BASE}/cross/request`,
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export const getCrossRequests = (
  params: BaseParams & { open?: boolean; page?: number; limit?: number } = {}
) =>
  callRestfulApi<PageVO<CrossRequestDTO>>({
    method: "GET",
    baseUrl: `${BASE}/cross/request`,
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

/** Requests to answer, and approved ones to sign */
export const countCrossRequests = (params: BaseParams = {}) =>
  callRestfulApi<number>({
    method: "GET",
    baseUrl: `${BASE}/cross/request/count`,
    abort: params.abort
  });

export const decideCrossRequest = (
  params: BaseParams & { uuid: string; approve: boolean; note?: string }
) =>
  callRestfulApi<CrossRequestDTO>({
    method: "POST",
    baseUrl: `${BASE}/cross/request/{uuid}/decision`,
    pathNames: { uuid: params.uuid },
    payload: { approve: params.approve, note: params.note },
    abort: params.abort
  });

export const signCrossRequest = (
  params: BaseParams & IdentityProof & { uuid: string }
) =>
  callRestfulApi<CaCertInfoDTO>({
    method: "POST",
    baseUrl: `${BASE}/cross/request/{uuid}/sign`,
    pathNames: { uuid: params.uuid },
    payload: { password: params.password, passkey: params.passkey },
    abort: params.abort
  });

export const cancelCrossRequest = (params: BaseParams & { uuid: string }) =>
  callRestfulApi<CrossRequestDTO>({
    method: "DELETE",
    baseUrl: `${BASE}/cross/request/{uuid}`,
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });

export const getCaCertificates = (params: BaseParams & { uuid: string }) =>
  callRestfulApi<CaCertificatesDTO>({
    method: "GET",
    baseUrl: `${BASE}/ca/{uuid}/certificates`,
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });

export const publishCaCertificate = (
  params: BaseParams & { caUuid: string; uuid: string; published: boolean }
) =>
  callRestfulApi<CaCertInfoDTO>({
    method: "PATCH",
    baseUrl: `${BASE}/ca/{caUuid}/certificates/{uuid}`,
    pathNames: { caUuid: params.caUuid, uuid: params.uuid },
    payload: { published: params.published },
    abort: params.abort
  });

export const revokeCaCertificate = (
  params: BaseParams & {
    caUuid: string;
    uuid: string;
    reason: RevocationReason;
  }
) =>
  callRestfulApi<CaCertInfoDTO>({
    method: "POST",
    baseUrl: `${BASE}/ca/{caUuid}/certificates/{uuid}/revoke`,
    pathNames: { caUuid: params.caUuid, uuid: params.uuid },
    payload: { reason: params.reason },
    abort: params.abort
  });
