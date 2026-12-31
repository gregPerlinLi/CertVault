import type {
  BaseParams,
  GroupDraft,
  GroupDTO,
  GroupMemberDTO,
  IdentityProof,
  PageParams,
  PageVO
} from "@api/types";
import { callRestfulApi } from "@api/index";

const BASE = "/api/v1/superadmin/group";

export const getGroups = (params: BaseParams & PageParams = {}) =>
  callRestfulApi<PageVO<GroupDTO>>({
    method: "GET",
    baseUrl: BASE,
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

/** Granting the superadmin role needs the password or a passkey */
export const createGroup = (params: IdentityProof & { group: GroupDraft }) =>
  callRestfulApi<GroupDTO>({ method: "POST", baseUrl: BASE, payload: params });

export const updateGroup = (
  params: IdentityProof & { uuid: string; group: GroupDraft }
) =>
  callRestfulApi<GroupDTO>({
    method: "PUT",
    baseUrl: `${BASE}/{uuid}`,
    pathNames: { uuid: params.uuid },
    payload: { ...params, uuid: undefined }
  });

export const deleteGroup = (uuid: string) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: `${BASE}/{uuid}`,
    pathNames: { uuid }
  });

export const getGroupMembers = (
  params: BaseParams & PageParams & { uuid: string }
) =>
  callRestfulApi<PageVO<GroupMemberDTO>>({
    method: "GET",
    baseUrl: `${BASE}/{uuid}/member`,
    pathNames: { uuid: params.uuid },
    searchParams: { ...params, uuid: undefined, abort: undefined },
    abort: params.abort
  });

export const addGroupMembers = (uuid: string, usernames: string[]) =>
  callRestfulApi({
    method: "POST",
    baseUrl: `${BASE}/{uuid}/member`,
    pathNames: { uuid },
    payload: { usernames }
  });

/** Only those added here; others have to leave at their provider */
export const removeGroupMembers = (uuid: string, usernames: string[]) =>
  callRestfulApi({
    method: "POST",
    baseUrl: `${BASE}/{uuid}/member/remove`,
    pathNames: { uuid },
    payload: { usernames }
  });
