/// <reference types="vite/client" />

declare module "vue" {
  interface GlobalDirectives {
    vAutoHeight: typeof import("@/utils/auto-height").vAutoHeight;
  }
}

export {};

declare global {
  /* WebAuthn JSON forms the DOM library only declares as any */
  interface RegistrationResponseJSON {
    id: string;
    rawId: string;
    type: "public-key";
    response: {
      clientDataJSON: string;
      attestationObject: string;
      transports: string[];
    };
    clientExtensionResults: Record<string, unknown>;
  }
  interface AuthenticationResponseJSON {
    id: string;
    rawId: string;
    type: "public-key";
    response: {
      clientDataJSON: string;
      authenticatorData: string;
      signature: string;
      userHandle?: string;
    };
    clientExtensionResults: Record<string, unknown>;
  }
}
