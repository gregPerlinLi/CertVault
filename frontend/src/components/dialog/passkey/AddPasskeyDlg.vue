<script setup lang="ts">
// Confirm who is asking, then let the browser create a passkey
import type { IdentityProof } from "@api/types";
import { createPasskey, getPasskeyCreationOptions } from "@api/user/passkey";
import { createCredential, isCancelled } from "@utils/webauthn";

/* Models */
const visible = defineModel<boolean>("visible");

// Emits
const emits = defineEmits<{ added: [] }>();

/* Services */
const { t } = useI18n();
const { success, info, error } = useNotify();
const { canConfirm } = usePasskeys();
const uid = useId();

/* Stores */
const { isPasswdInit } = useUserStore();

/* Reactive */
const name = ref("");
const password = ref("");
const busy = ref(false);

/* Computed */
/** Accounts with neither a password nor a passkey: the server asks for a recent sign-in instead */
const noMethod = computed(
  () => isPasswdInit.value === false && !canConfirm.value
);

/* Actions */
const add = async (proof: IdentityProof) => {
  busy.value = true;
  try {
    const options = await getPasskeyCreationOptions(proof);
    const credential = await createCredential(options);
    await createPasskey({ name: name.value || undefined, credential });
    success(t("passkey.added"));
    emits("added");
    visible.value = false;
  } catch (err: unknown) {
    if (isCancelled(err)) {
      info(t("passkey.cancelled"), undefined, 4000);
    } else if ((err as Error).name === "InvalidStateError") {
      error(t("passkey.exists"), t("passkey.addFailed"));
    } else {
      error((err as Error).message, t("passkey.addFailed"));
    }
  }
  password.value = "";
  busy.value = false;
};

/* Watches */
watch(visible, (open) => {
  if (open) {
    name.value = "";
    password.value = "";
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-shield"
    width="30rem"
    :closable="!busy"
    :subtitle="t('passkey.addSubtitle')"
    :title="t('passkey.add')">
    <form
      :id="`${uid}-form`"
      class="flex flex-col gap-4"
      @submit.prevent="add({ password })">
      <Field
        :for="`${uid}-name`"
        :hint="t('passkey.nameHint')"
        :label="t('passkey.name')">
        <InputText
          :id="`${uid}-name`"
          v-model.trim="name"
          autocomplete="off"
          maxlength="100"
          :disabled="busy"
          :placeholder="t('passkey.namePlaceholder')" />
      </Field>
      <p v-if="noMethod" class="text-ink-muted text-sm">
        {{ t("passkey.recentLogin") }}
      </p>
      <IdentityField
        v-else
        v-model="password"
        :disabled="busy"
        :input-id="`${uid}-password`"
        @passkey="add" />
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        type="submit"
        :disabled="!noMethod && !password"
        :form="`${uid}-form`"
        :label="t('passkey.continue')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
