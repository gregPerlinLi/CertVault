import type { AuditLogDTO, BaseParams, PageVO } from "@api/types";
import type { AuditFilterParams } from "@api/superadmin/audit";
import { callRestfulApi } from "@api/index";

export interface GetOwnAuditLogsParams
  extends BaseParams, Omit<AuditFilterParams, "actor" | "ip"> {
  page?: number;
  limit?: number;
}
export const getOwnAuditLogs = (params: GetOwnAuditLogsParams = {}) =>
  callRestfulApi<PageVO<AuditLogDTO>>({
    method: "GET",
    baseUrl: "/api/v1/user/audit",
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });
