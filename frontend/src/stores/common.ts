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
  const loadOidcProviders = async () => {
    oidcProviders.value =
      (await getOidcProviders({ abort: { timeout: -1 } })) ?? [];
  };
  const initialize = async (toast?: ToastServiceMethods) => {
    const { t } = useI18n();

    // Check flag
    if (initialized.value) {
      return;
    }

    // Try to get OIDC providers, and the name and logo
    try {
      await Promise.all([loadOidcProviders(), useBranding().load()]);
    } catch (err: unknown) {
      toast?.add({
        severity: "error",
        summary: t("auth.oidcFailed"),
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
        summary: t("auth.authFailed"),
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

    initialize,
    loadOidcProviders
  };
});
