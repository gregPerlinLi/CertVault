import type {
  BaseParams,
  MessageCategory,
  MessageDTO,
  PageParams,
  PageVO
} from "@api/types";
import { callRestfulApi } from "@api/index";

const BASE = "/api/v1/user/message";

export interface GetMessagesParams extends BaseParams, PageParams {
  /** Only unread ones */
  unread?: boolean;
  category?: MessageCategory;
}
export const getMessages = (params: GetMessagesParams) =>
  callRestfulApi<PageVO<MessageDTO>>({
    method: "GET",
    baseUrl: BASE,
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

export const countUnread = (params: BaseParams = {}) =>
  callRestfulApi<number>({
    method: "GET",
    baseUrl: `${BASE}/unread`,
    abort: params.abort
  });

/** Without uuids: all. Returns how many are still unread */
export const readMessages = (params: BaseParams & { uuids?: string[] } = {}) =>
  callRestfulApi<number>({
    method: "POST",
    baseUrl: `${BASE}/read`,
    payload: { uuids: params.uuids },
    abort: params.abort
  });

/** Returns how many are still unread */
export const deleteMessage = (params: BaseParams & { uuid: string }) =>
  callRestfulApi<number>({
    method: "DELETE",
    baseUrl: `${BASE}/{uuid}`,
    pathNames: { uuid: params.uuid },
    abort: params.abort
  });
