import type {
  BaseParams,
  CertChainDTO,
  CertDetailDTO,
  CertPrivkeyDTO,
  InspectResultDTO,
  PrivkeyDetailDTO
} from "@api/types";
import { callRestfulApi } from "@api/index";

export interface AnalyzeCertParams extends BaseParams {
  cert: string;
}
export const analyzeCert = (params: AnalyzeCertParams) =>
  callRestfulApi<CertDetailDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/analyze",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export interface InspectParams extends BaseParams {
  /** BASE64 encoded PEM text or DER bytes */
  input: string;
  /** Password of a PKCS#12 (PFX) file */
  password?: string;
}
/** Detects certificate, chain or private key and returns the matching analysis */
export const inspectInput = (params: InspectParams) =>
  callRestfulApi<InspectResultDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/inspect",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export interface AnalyzeCertChainParams extends BaseParams {
  /** BASE64 encoded PEM text with one or more certificates */
  chain: string;
}
export const analyzeCertChain = (params: AnalyzeCertChainParams) =>
  callRestfulApi<CertChainDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/chain/analyze",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export interface AnalyzePrivkeyParams extends BaseParams {
  /** BASE64 encoded PEM private key */
  privkey: string;
}
export const analyzePrivkey = (params: AnalyzePrivkeyParams) =>
  callRestfulApi<PrivkeyDetailDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/privkey/analyze",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export interface ConvertPemToPfxParams extends BaseParams {
  /** BASE64 encoded PEM certificate */
  cert: string;
  /** BASE64 encoded PEM private key */
  privkey?: string;
  password?: string;
  /** PBE-SHA1-3DES + HMAC-SHA1 for older systems instead of AES-256 + HMAC-SHA256 */
  compatible?: boolean;
}
/** Returns the BASE64 encoded PKCS#12 file */
export const convertPemToPfx = (params: ConvertPemToPfxParams) =>
  callRestfulApi<string>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/convert/pem/to/pfx",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

export interface ConvertCertParams extends BaseParams {
  cert: string;
  privkey?: string;
}
/** Input: BASE64 encoded PEM. Output: BASE64 encoded DER */
export const convertPemToDer = (params: ConvertCertParams) =>
  callRestfulApi<CertPrivkeyDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/convert/pem/to/der",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });

/** Input: BASE64 encoded DER. Output: BASE64 encoded PEM */
export const convertDerToPem = (params: ConvertCertParams) =>
  callRestfulApi<CertPrivkeyDTO>({
    method: "POST",
    baseUrl: "/api/v1/user/cert/convert/der/to/pem",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });
