import type {
  AuditAction,
  AuditCategory,
  AuditClient,
  AuditLogDTO,
  AuditRisk,
  BaseParams,
  PageVO
} from "@api/types";
import { callRestfulApi } from "@api/index";
import {
  getAccessToken,
  isAccessTokenExpiring,
  refreshAccessToken
} from "@api/auth-token";

export interface AuditFilterParams {
  /** ISO date-time */
  from?: string;
  to?: string;
  actor?: string;
  category?: AuditCategory;
  action?: AuditAction;
  risk?: AuditRisk;
  success?: boolean;
  ip?: string;
  keyword?: string;
  client?: AuditClient;
}

export interface GetAuditLogsParams extends BaseParams, AuditFilterParams {
  page?: number;
  limit?: number;
  orderBy?: "time" | "actor";
  isAsc?: boolean;
}
export const getAuditLogs = (params: GetAuditLogsParams = {}) =>
  callRestfulApi<PageVO<AuditLogDTO>>({
    method: "GET",
    baseUrl: "/api/v1/superadmin/audit",
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

/** Download matching entries as a file; returns the file name */
export const exportAuditLogs = async (
  format: "csv" | "json",
  filter: AuditFilterParams
) => {
  const params = new URLSearchParams(
    Object.entries({ format, ...filter })
      .filter(([, v]) => v !== undefined && v !== null && v !== "")
      .map(([k, v]) => [k, String(v)])
  );
  const send = () => {
    const token = getAccessToken();
    return fetch(`/api/v1/superadmin/audit/export?${params}`, {
      headers: token === null ? {} : { Authorization: `Bearer ${token}` }
    });
  };
  if (isAccessTokenExpiring()) {
    await refreshAccessToken().catch(() => undefined);
  }
  let resp = await send();
  if (resp.status === 401) {
    await refreshAccessToken();
    resp = await send();
  }
  const type = resp.headers.get("Content-Type") ?? "";
  if (!resp.ok || (format === "csv" && type.includes("application/json"))) {
    // Refused (or an error body): report the server message
    let msg = `HTTP: ${resp.statusText} (${resp.status})`;
    try {
      const json = await resp.json();
      msg = `${json.msg} (${json.code})`;
    } catch {
      // keep the HTTP status
    }
    throw Error(msg);
  }
  const blob = await resp.blob();
  if (format === "json" && blob.size < 512) {
    // A refused export is a small JSON object, not an array
    const text = await blob.text();
    if (text.trimStart().startsWith("{")) {
      const json = JSON.parse(text);
      throw Error(`${json.msg} (${json.code})`);
    }
  }
  const disposition = resp.headers.get("Content-Disposition") ?? "";
  const name =
    /filename="([^"]+)"/.exec(disposition)?.[1] ?? `certvault-audit.${format}`;
  return { name, blob };
};
