import type { BaseParams } from "@api/types";
import { callRestfulApi } from "@api/index";

export const getAbout = (params: BaseParams = {}) =>
  callRestfulApi<{ version: string }>({
    method: "GET",
    baseUrl: "/api/v1/user/about",
    abort: params.abort
  });
