import type {
  BaseParams,
  IdentityProof,
  OidcDiscoveryDTO,
  OidcProviderDraft,
  OidcProviderSettingDTO
} from "@api/types";
import { callRestfulApi } from "@api/index";

const BASE = "/api/v1/superadmin/oidc";

export const getOidcSettings = (params: BaseParams = {}) =>
  callRestfulApi<OidcProviderSettingDTO[]>({
    method: "GET",
    baseUrl: BASE,
    abort: params.abort
  });

/** Endpoints the issuer publishes; the server fetches them */
export const discoverOidc = (issuer: string) =>
  callRestfulApi<OidcDiscoveryDTO>({
    method: "POST",
    baseUrl: `${BASE}/discover`,
    payload: { issuer },
    abort: { timeout: 20000 }
  });

export const saveOidcProvider = (
  params: IdentityProof & {
    id: string;
    create: boolean;
    provider: OidcProviderDraft;
  }
) =>
  callRestfulApi<OidcProviderSettingDTO>({
    method: "PUT",
    baseUrl: `${BASE}/{id}`,
    pathNames: { id: params.id },
    payload: { ...params, id: undefined }
  });

/** Deletes it, or goes back to the provider of the environment it replaces */
export const deleteOidcProvider = (id: string, proof: IdentityProof) =>
  callRestfulApi({
    method: "POST",
    baseUrl: `${BASE}/{id}/delete`,
    pathNames: { id },
    payload: proof
  });
