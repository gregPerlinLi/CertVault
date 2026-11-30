import type { OidcProviderDTO } from "@api/types";
import type { ToastServiceMethods } from "primevue/toastservice";
import { getOidcProviders } from "@api/authentication/oauth";
import { resumeSession } from "@api/authentication";

// Export store
export const useCommonStore = createGlobalState(() => {
  /* States */
  const initialized = ref(false);
  const oidcProviders = ref<OidcProviderDTO[] | null>(null);

  /* Getters */

  /* Actions */
  const initialize = async (toast?: ToastServiceMethods) => {
    // Check flag
    if (initialized.value) {
      return;
    }

    // Try to get OIDC providers
    try {
      const provider = await getOidcProviders({ abort: { timeout: -1 } });
      if (provider !== null) {
        oidcProviders.value = provider;
      }
    } catch (err: unknown) {
      toast?.add({
        severity: "error",
        summary: "Failed to Get OIDC Provider",
        detail: (err as Error).message,
        life: 5000
      });
    }

    // Try to resume the session (refresh token cookie)
    try {
      const user = useUserStore();
      user.update(await resumeSession());
    } catch (err: unknown) {
      toast?.add({
        severity: "error",
        summary: "Authentication Failed",
        detail: (err as Error).message,
        life: 5000
      });
    }

    // Done
    initialized.value = true;
  };

  // Returns
  return {
    initialized,
    oidcProviders,

    initialize
  };
});
