import { callRestfulApi } from "@api/index";
import { type AccessTokenDTO, setAccessToken } from "@api/auth-token";

export const getPasskeyInfo = () =>
  callRestfulApi<{ enabled: boolean; rpId: string | null }>({
    method: "GET",
    baseUrl: "/api/v1/auth/passkey"
  });

export const getPasskeyLoginOptions = () =>
  callRestfulApi<PublicKeyCredentialRequestOptionsJSON>({
    method: "POST",
    baseUrl: "/api/v1/auth/passkey/options"
  });

export const loginWithPasskey = async (
  credential: AuthenticationResponseJSON
) => {
  const dto = await callRestfulApi<AccessTokenDTO>({
    method: "POST",
    baseUrl: "/api/v1/auth/passkey/login",
    payload: credential,
    abort: { timeout: 20000 }
  });
  setAccessToken(dto);
  return dto.profile;
};
