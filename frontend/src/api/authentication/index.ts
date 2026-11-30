import type { BaseParams } from "@api/types";
import { callRestfulApi } from "@api/index";
import {
  type AccessTokenDTO,
  refreshAccessToken,
  setAccessToken
} from "@api/auth-token";

export interface LoginParams extends BaseParams {
  username: string;
  password: string;
}
export const login = async (params: LoginParams) => {
  const dto = await callRestfulApi<AccessTokenDTO>({
    method: "POST",
    baseUrl: "/api/v1/auth/login",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });
  setAccessToken(dto);
  return dto.profile;
};

/** Resume the session from the refresh token cookie */
export const resumeSession = async () => (await refreshAccessToken()).profile;

export const logout = async (params: BaseParams = {}) => {
  try {
    await callRestfulApi({
      method: "DELETE",
      baseUrl: "/api/v1/auth/logout",
      abort: params.abort
    });
  } finally {
    setAccessToken(null);
  }
};
