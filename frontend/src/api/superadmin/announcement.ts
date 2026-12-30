import type { BaseParams } from "@api/types";
import { callRestfulApi } from "@api/index";

const BASE = "/api/v1/superadmin/announcement";

/** A message to every user; returns its UUID */
export const sendAnnouncement = (
  params: BaseParams & { title: string; body?: string }
) =>
  callRestfulApi<string>({
    method: "POST",
    baseUrl: BASE,
    payload: { title: params.title, body: params.body },
    abort: params.abort
  });

/** Deletes it from the messages of every user */
export const withdrawAnnouncement = (params: BaseParams & { uuid: string }) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: `${BASE}/{uuid}`,
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });
