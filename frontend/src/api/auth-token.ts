import type { ResultVO, UserProfileDTO } from "@api/types";

export interface AccessTokenDTO {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  profile: UserProfileDTO;
}

/* The access token only lives in memory; the refresh token is an HttpOnly cookie */
let accessToken: string | null = null;
let expiresAt = 0;
let pendingRefresh: Promise<AccessTokenDTO> | null = null;

export const getAccessToken = () => accessToken;

export const setAccessToken = (dto: AccessTokenDTO | null) => {
  accessToken = dto?.accessToken ?? null;
  expiresAt = dto ? Date.now() + dto.expiresIn * 1000 : 0;
};

/** Whether the access token expires within the next 30 seconds */
export const isAccessTokenExpiring = () =>
  accessToken !== null && Date.now() > expiresAt - 30000;

/**
 * Exchange the refresh token cookie for a new access token.
 * Concurrent callers share a single request, so the refresh token is only rotated once.
 */
export const refreshAccessToken = () => {
  if (pendingRefresh === null) {
    pendingRefresh = (async () => {
      try {
        const resp = await fetch("/api/v1/auth/refresh", {
          method: "POST",
          credentials: "same-origin",
          signal: AbortSignal.timeout(10000)
        });
        const json: ResultVO<AccessTokenDTO> = await resp.json();
        if (json.code !== 200 || json.data === null) {
          setAccessToken(null);
          throw Error(`${json.msg} (${json.code})`);
        }
        setAccessToken(json.data);
        return json.data;
      } finally {
        pendingRefresh = null;
      }
    })();
  }
  return pendingRefresh;
};
