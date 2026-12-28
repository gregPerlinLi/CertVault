// navigator.credentials with the JSON forms the server uses. The browser's own conversions
// (parseCreationOptionsFromJSON, toJSON) are missing in Safari before 18.4 and in some password managers.

const decode = (v: string) =>
  Uint8Array.from(atob(v.replace(/-/g, "+").replace(/_/g, "/")), (c) =>
    c.charCodeAt(0)
  );
const encode = (v: ArrayBuffer) =>
  btoa(Array.from(new Uint8Array(v), (b) => String.fromCharCode(b)).join(""))
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/, "");
const descriptors = (list?: PublicKeyCredentialDescriptorJSON[]) =>
  list?.map((d) => ({
    ...d,
    id: decode(d.id)
  })) as PublicKeyCredentialDescriptor[] | undefined;

export const webauthnSupported = () =>
  window.isSecureContext && typeof window.PublicKeyCredential === "function";

/** The user closed the prompt, let it time out, or something newer replaced it */
export const isCancelled = (err: unknown) =>
  err instanceof DOMException &&
  (err.name === "NotAllowedError" || err.name === "AbortError");

export const createCredential = async (
  options: PublicKeyCredentialCreationOptionsJSON
): Promise<RegistrationResponseJSON> => {
  const credential = (await navigator.credentials.create({
    publicKey: {
      ...options,
      challenge: decode(options.challenge),
      user: { ...options.user, id: decode(options.user.id) },
      excludeCredentials: descriptors(options.excludeCredentials)
    } as PublicKeyCredentialCreationOptions
  })) as PublicKeyCredential;
  const response = credential.response as AuthenticatorAttestationResponse;
  return {
    id: credential.id,
    rawId: credential.id,
    type: "public-key",
    response: {
      clientDataJSON: encode(response.clientDataJSON),
      attestationObject: encode(response.attestationObject),
      transports: response.getTransports?.() ?? []
    },
    clientExtensionResults: {}
  };
};

export const getCredential = async (
  options: PublicKeyCredentialRequestOptionsJSON,
  extra: { mediation?: "conditional"; signal?: AbortSignal } = {}
): Promise<AuthenticationResponseJSON> => {
  const credential = (await navigator.credentials.get({
    ...extra,
    publicKey: {
      ...options,
      challenge: decode(options.challenge),
      allowCredentials: descriptors(options.allowCredentials)
    } as PublicKeyCredentialRequestOptions
  })) as PublicKeyCredential;
  const response = credential.response as AuthenticatorAssertionResponse;
  return {
    id: credential.id,
    rawId: credential.id,
    type: "public-key",
    response: {
      clientDataJSON: encode(response.clientDataJSON),
      authenticatorData: encode(response.authenticatorData),
      signature: encode(response.signature),
      userHandle: response.userHandle ? encode(response.userHandle) : undefined
    },
    clientExtensionResults: {}
  };
};

/** Lets the password manager drop a passkey the server no longer knows, where supported */
export const forgetCredential = (rpId: string, credentialId: string) => {
  const api = window.PublicKeyCredential as unknown as {
    signalUnknownCredential?: (o: object) => Promise<void>;
  };
  api?.signalUnknownCredential?.({ rpId, credentialId }).catch(() => undefined);
};
