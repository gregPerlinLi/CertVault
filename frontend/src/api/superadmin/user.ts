import type {
  BaseParams,
  LoginRecordDTO,
  PageParams,
  PageVO,
  UserProfileDTO
} from "@api/types";
import { callRestfulApi } from "@api/index";

export interface GetAllLoginRecsParams
  extends
    BaseParams,
    Omit<
      PageParams<
        | "user"
        | "loginTime"
        | "ip"
        | "region"
        | "province"
        | "city"
        | "platform"
        | "os"
        | "browser"
      >,
      "keyword"
    > {
  username: string;
  status?: -1 | 0 | 1;
}
export const getUsrAllLoginRecs = (params: GetAllLoginRecsParams) =>
  callRestfulApi<PageVO<LoginRecordDTO>>({
    method: "GET",
    baseUrl: "/api/v1/superadmin/user/session/{username}",
    pathNames: params,
    searchParams: { ...params, username: undefined, abort: undefined },
    abort: params.abort
  });

export interface CreateMultiUsrsParams extends BaseParams {
  list: {
    username: string;
    displayName: string;
    email: string;
    password: string;
    role: 1 | 2 | 3;
  }[];
}
export const createMultiUsrs = (params: CreateMultiUsrsParams) =>
  callRestfulApi({
    method: "POST",
    baseUrl: "/api/v1/superadmin/users/create",
    payload: params.list,
    abort: params.abort
  });

export interface UpdateUsrInfoParams extends BaseParams {
  username: string;
  displayName?: string;
  email?: string;
  newPassword?: string;
  /** Also remove every passkey of the user */
  removePasskeys?: boolean;
  /** Also revoke every API token and authorized application of the user */
  revokeTokens?: boolean;
}
export const updateUsrInfo = (params: UpdateUsrInfoParams) =>
  callRestfulApi({
    method: "PATCH",
    baseUrl: "/api/v1/superadmin/user/{username}",
    pathNames: params,
    payload: { ...params, username: undefined, abort: undefined },
    abort: params.abort
  });

export interface UpdateMultiUsrRolesParams extends BaseParams {
  role: 1 | 2 | 3;
  usernames: string[];
}
export const updateMultiUsrRoles = (params: UpdateMultiUsrRolesParams) =>
  callRestfulApi({
    method: "PATCH",
    baseUrl: "/api/v1/superadmin/users/role",
    payload: params.usernames.map((username) => ({
      username,
      role: params.role
    })),
    abort: params.abort
  });

export interface DeleteMultiUsrsParams extends BaseParams {
  usernames: string[];
}
export const deleteMultiUsrs = (params: DeleteMultiUsrsParams) =>
  callRestfulApi({
    method: "POST",
    baseUrl: "/api/v1/superadmin/users/delete",
    payload: params.usernames,
    abort: params.abort
  });

export interface ForceLogoutUsrParams extends BaseParams {
  username: string;
}
export const forceLogoutUsr = (params: ForceLogoutUsrParams) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: "/api/v1/superadmin/user/{username}/logout",
    pathNames: params,
    abort: params.abort
  });

export interface ForceLogoutAnySessionParams extends BaseParams {
  uuid: string;
}
export const forceLogoutAnySession = (params: ForceLogoutAnySessionParams) =>
  callRestfulApi({
    method: "DELETE",
    baseUrl: "/api/v1/superadmin/session/{uuid}/logout",
    pathNames: params,
    abort: params.abort
  });

export interface GetAllUsrsLoginRecsParams
  extends
    BaseParams,
    PageParams<
      | "user"
      | "status"
      | "loginTime"
      | "ip"
      | "region"
      | "province"
      | "city"
      | "platform"
      | "os"
      | "browser"
    > {
  status?: -1 | 0 | 1;
}
export const getAllUsrsLoginRecs = (params: GetAllUsrsLoginRecsParams = {}) =>
  callRestfulApi<PageVO<LoginRecordDTO>>({
    method: "GET",
    baseUrl: "/api/v1/superadmin/user/session",
    searchParams: { ...params, abort: undefined },
    abort: params.abort
  });

export interface CreateUsrParams extends BaseParams {
  username: string;
  displayName: string;
  email: string;
  password: string;
  role: 1 | 2 | 3;
}
export const createUsr = (params: CreateUsrParams) =>
  callRestfulApi<UserProfileDTO>({
    method: "POST",
    baseUrl: "/api/v1/superadmin/user",
    payload: { ...params, abort: undefined },
    abort: params.abort
  });
