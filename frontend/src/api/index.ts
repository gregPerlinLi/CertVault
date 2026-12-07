import type { RestfulApiOption, ResultVO } from "@api/types";
import { useUserStore } from "@/stores/user";
import router from "@/router";
import {
  getAccessToken,
  isAccessTokenExpiring,
  refreshAccessToken,
  setAccessToken
} from "@api/auth-token";

/* Utilities */
const createURLFromTemplate = (baseUrl: string, params: Record<string, any>) =>
  Object.entries(params)
    .filter(([_, v]) => typeof v === "string")
    .reduce(
      (prev, [k, v]) => prev.replace(`{${k}}`, encodeURIComponent(v)),
      baseUrl
    );

const createURLSearchParams = (params: Record<string, any>) =>
  new URLSearchParams(
    Object.entries(params)
      .filter(([_, v]) => v !== undefined && v !== null)
      .map(([k, v]) => [k, String(v)])
  );

// Wrapper
export const callRestfulApi = async <U = null>(
  opts: RestfulApiOption
): Promise<U> => {
  const pathname = createURLFromTemplate(opts.baseUrl, opts.pathNames ?? {});
  const params = createURLSearchParams(opts.searchParams ?? {});
  const uri = params.size > 0 ? `${pathname}?${params}` : pathname;

  const signal = AbortSignal.any(
    [
      typeof opts.abort?.timeout === "number"
        ? opts.abort.timeout < 0
          ? null
          : AbortSignal.timeout(opts.abort.timeout)
        : AbortSignal.timeout(10000),
      opts.abort?.signal ?? null
    ].filter((s) => s !== null)
  );

  const send = () => {
    const headers: Record<string, string> = {};
    if (opts.method !== "GET" && opts.method !== "DELETE") {
      headers["Content-Type"] = "application/json";
    }
    const token = getAccessToken();
    if (token !== null) {
      headers["Authorization"] = `Bearer ${token}`;
    }
    return fetch(uri, {
      method: opts.method,
      headers,
      body:
        opts.payload !== undefined ? JSON.stringify(opts.payload) : undefined,
      signal
    } satisfies RequestInit);
  };

  // Refresh ahead of expiry to avoid a failed round trip
  if (isAccessTokenExpiring()) {
    await refreshAccessToken().catch(() => undefined);
  }

  let resp = await send();
  if (resp.status === 401 && getAccessToken() !== null) {
    // The access token expired or the session ended: refresh once and retry
    try {
      await refreshAccessToken();
      resp = await send();
    } catch {
      // Fall through and report the original 401
    }
  }

  let json: ResultVO<U>;
  try {
    json = await resp.json();
  } catch {
    throw Error(`HTTP: ${resp.statusText} (${resp.status})`);
  }
  if (json.code < 200 || json.code >= 300) {
    const user = useUserStore();
    if (json.code === 401 && user.isSignedIn.value) {
      setTimeout(() => {
        setAccessToken(null);
        user.clear();
        router.push("/");
      });
    }

    throw Error(`${json.msg} (${json.code})`);
  }

  return json.data!;
};
