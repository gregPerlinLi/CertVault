import type { BaseParams, IdentityProof, PasskeyDTO } from "@api/types";
import { callRestfulApi } from "@api/index";

const BASE = "/api/v1/user/passkey";

export const getPasskeys = (params: BaseParams = {}) =>
  callRestfulApi<PasskeyDTO[]>({
    method: "GET",
    baseUrl: BASE,
    abort: params.abort
  });

/** Options for navigator.credentials.create(), after confirming who is asking */
export const getPasskeyCreationOptions = (proof: IdentityProof) =>
  callRestfulApi<PublicKeyCredentialCreationOptionsJSON>({
    method: "POST",
    baseUrl: `${BASE}/options`,
    payload: proof
  });

export const createPasskey = (params: {
  name?: string;
  credential: RegistrationResponseJSON;
}) =>
  callRestfulApi<PasskeyDTO>({
    method: "POST",
    baseUrl: BASE,
    payload: params
  });

export const renamePasskey = (params: { uuid: string; name: string }) =>
  callRestfulApi<PasskeyDTO>({
    method: "PATCH",
    baseUrl: `${BASE}/{uuid}`,
    pathNames: { uuid: params.uuid },
    payload: { name: params.name }
  });

export const deletePasskey = (params: { uuid: string }) =>
  callRestfulApi<PasskeyDTO>({
    method: "DELETE",
    baseUrl: `${BASE}/{uuid}`,
    pathNames: { uuid: params.uuid }
  });

/** Options for confirming one sensitive operation */
export const getPasskeyConfirmOptions = () =>
  callRestfulApi<PublicKeyCredentialRequestOptionsJSON>({
    method: "POST",
    baseUrl: `${BASE}/confirm/options`
  });
