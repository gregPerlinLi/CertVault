import type { IdentityProof, PasskeyDTO } from "@api/types";
import { getPasskeyInfo } from "@api/authentication/passkey";
import { getPasskeyConfirmOptions, getPasskeys } from "@api/user/passkey";
import { getCredential, webauthnSupported } from "@utils/webauthn";

/** Passkeys of the signed-in user, shared by the security page and everything that asks for confirmation */
export const usePasskeys = createGlobalState(() => {
  const { username } = useUserStore();

  /* States */
  const enabled = ref(false);
  const rpId = ref<string | null>(null);
  const passkeys = ref<PasskeyDTO[] | null>(null);
  let info: Promise<void> | undefined;

  /* Getters */
  /** The server offers passkeys and this browser can use them */
  const available = computed(() => enabled.value && webauthnSupported());
  const canConfirm = computed(
    () => available.value && (passkeys.value?.length ?? 0) > 0
  );

  /* Actions */
  /** Asked once, or again after the system settings changed */
  const loadInfo = (again = false) => {
    if (again) {
      info = undefined;
    }
    return (info ??= getPasskeyInfo()
      .then((i) => {
        enabled.value = i.enabled;
        rpId.value = i.rpId;
      })
      .catch(() => {
        info = undefined;
      }));
  };
  const load = async () => {
    const owner = username.value;
    const list = await getPasskeys();
    if (username.value === owner) {
      passkeys.value = list ?? [];
    }
  };
  /** For confirmations: without an answer only the password is offered */
  const ensure = async () => {
    await loadInfo();
    if (available.value && passkeys.value === null) {
      await load().catch(() => undefined);
    }
  };
  /** Ask for a passkey, for one sensitive operation */
  const confirm = async (): Promise<IdentityProof> => ({
    passkey: await getCredential(await getPasskeyConfirmOptions())
  });

  watch(username, () => (passkeys.value = null));

  return {
    enabled,
    rpId,
    passkeys,
    available,
    canConfirm,
    loadInfo,
    load,
    ensure,
    confirm
  };
});
