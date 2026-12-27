import type { BaseParams } from "@api/types";
import { callRestfulApi } from "@api/index";

/** Needs no sign-in. The logo is an https address or a data URL, empty for the built-in one */
export const getBranding = (params: BaseParams = {}) =>
  callRestfulApi<{ name: string; logo: string }>({
    method: "GET",
    baseUrl: "/api/v1/auth/branding",
    abort: params.abort
  });
