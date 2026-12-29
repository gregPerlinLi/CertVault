import { logout } from "@api/authentication";
import { useConfirm } from "primevue/useconfirm";

/** Signing out after a confirmation, for the account menu and the command palette */
export const useSignOut = () => {
  const router = useRouter();
  const confirm = useConfirm();
  const { t } = useI18n();
  const { success, info, error, remove } = useNotify();
  const user = useUserStore();

  const busy = ref(false);
  const trySignOut = () =>
    confirm.require({
      header: t("auth.signOutHeader"),
      message: t("auth.signOutMessage"),
      icon: "pi pi-sign-out",
      acceptProps: { severity: "danger", label: t("auth.signOut") },
      accept: async () => {
        busy.value = true;
        const msg = info(t("auth.signingOut"));

        try {
          await logout({ abort: { timeout: -1 } });

          user.clear();
          router.push("/");
          success(t("auth.signedOut"));
        } catch (err: unknown) {
          error((err as Error).message, t("auth.signOutFailed"));
        }

        remove(msg);
        busy.value = false;
      }
    });

  return { busy, trySignOut };
};
