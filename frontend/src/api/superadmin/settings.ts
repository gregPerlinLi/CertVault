import type { BaseParams, IdentityProof, SystemSettingDTO } from "@api/types";
import { callRestfulApi } from "@api/index";

const BASE = "/api/v1/superadmin/settings";

export const getSystemSettings = (params: BaseParams = {}) =>
  callRestfulApi<SystemSettingDTO[]>({
    method: "GET",
    baseUrl: BASE,
    abort: params.abort
  });

/** null goes back to the environment variable. All values are applied or none. */
export const updateSystemSettings = (
  params: IdentityProof & { values: Record<string, string | null> }
) =>
  callRestfulApi<{ key: string; from: string; to: string }[]>({
    method: "PATCH",
    baseUrl: BASE,
    payload: params
  });
