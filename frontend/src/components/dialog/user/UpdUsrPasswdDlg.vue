<script setup lang="ts">
import type { UserProfileDTO } from "@/api/types";
import { updateUsrInfo } from "@/api/superadmin/user";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const props = defineProps<{ user: UserProfileDTO | null }>();

/* Services */
const { t } = useI18n();
const { success, info, error, remove } = useNotify();

/* Reactive */
const invalid = ref(false);
const busy = ref(false);
const newPassword = ref("");
const removePasskeys = ref(false);
const revokeTokens = ref(false);

/* Actions */
const submit = async () => {
  if (props.user === null) {
    return;
  }

  invalid.value = false;
  busy.value = true;
  const msg = info(t("resetPasswd.progress"));

  try {
    await updateUsrInfo({
      username: props.user.username,
      newPassword: newPassword.value,
      removePasskeys: removePasskeys.value || undefined,
      revokeTokens: revokeTokens.value || undefined
    });
    visible.value = false;
    success(t("resetPasswd.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("resetPasswd.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watches */
watch(visible, () => {
  if (!visible.value) {
    invalid.value = false;
    busy.value = false;
    newPassword.value = "";
    removePasskeys.value = false;
    revokeTokens.value = false;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-key"
    width="28rem"
    :closable="!busy"
    :subtitle="t('resetPasswd.subtitle', { name: user?.displayName ?? '' })"
    :title="t('resetPasswd.title')">
    <form
      id="reset-passwd-form"
      class="flex flex-col gap-4"
      @submit.prevent="submit">
      <Field
        for="reset-passwd"
        required
        :hint="t('resetPasswd.hint')"
        :label="t('resetPasswd.label')">
        <Password
          v-model="newPassword"
          input-class="w-full"
          input-id="reset-passwd"
          :disabled="busy"
          :feedback="false"
          :input-props="{ autocomplete: 'new-password' }"
          :invalid="invalid"
          required
          toggle-mask />
      </Field>
      <label
        class="cursor-pointer flex gap-2.5 items-start"
        for="reset-passkeys">
        <Checkbox
          v-model="removePasskeys"
          binary
          input-id="reset-passkeys"
          :disabled="busy" />
        <span class="flex flex-col">
          <span class="text-ink text-sm">{{ t("resetPasswd.passkeys") }}</span>
          <span class="text-ink-muted text-xs">{{
            t("resetPasswd.passkeysHint")
          }}</span>
        </span>
      </label>
      <label class="cursor-pointer flex gap-2.5 items-start" for="reset-tokens">
        <Checkbox
          v-model="revokeTokens"
          binary
          input-id="reset-tokens"
          :disabled="busy" />
        <span class="flex flex-col">
          <span class="text-ink text-sm">{{ t("resetPasswd.tokens") }}</span>
          <span class="text-ink-muted text-xs">{{
            t("resetPasswd.tokensHint")
          }}</span>
        </span>
      </label>
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        form="reset-passwd-form"
        type="submit"
        :disabled="newPassword.length === 0"
        :label="t('common.update')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
