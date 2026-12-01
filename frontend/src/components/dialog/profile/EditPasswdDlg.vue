<script setup lang="ts">
import { updateProfile } from "@api/user/user";

/* Models */
const visible = defineModel<boolean>("visible");
const newPassword = defineModel<string>("new-password");

/* Services */
const { t } = useI18n();
const { success, info, warn, error, remove } = useNotify();

/* Stores */
const { isPasswdInit } = useUserStore();

/* Reactive */
const invalid = ref(false);
const busy = ref(false);

const oldPassword = ref("");

/* Actions */
const submit = async () => {
  invalid.value = false;

  if (isPasswdInit.value && oldPassword.value.length === 0) {
    invalid.value = true;
    warn(t("profile.oldRequired"));
    return;
  }

  busy.value = true;
  const msg = info(t("profile.progress"));

  try {
    await updateProfile({
      oldPassword: oldPassword.value,
      newPassword: newPassword.value
    });
    visible.value = false;
    success(t("profile.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("profile.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watches */
watch(visible, (newValue) => {
  if (!newValue) {
    invalid.value = false;
    busy.value = false;
    oldPassword.value = "";
    newPassword.value = "";
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-lock"
    width="28rem"
    :closable="!busy"
    :title="isPasswdInit ? t('profile.confirmOld') : t('profile.confirmInit')">
    <form id="confirm-passwd-form" @submit.prevent="submit">
      <Field
        v-if="isPasswdInit"
        for="old-passwd"
        required
        :label="t('profile.oldPassword')">
        <Password
          v-model="oldPassword"
          input-class="w-full"
          input-id="old-passwd"
          :disabled="busy"
          :feedback="false"
          :input-props="{ autocomplete: 'current-password' }"
          :invalid="invalid"
          toggle-mask />
      </Field>
      <p v-else class="text-ink-muted text-sm leading-relaxed">
        {{ t("profile.initMessage") }}
      </p>
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        form="confirm-passwd-form"
        type="submit"
        :label="t('common.confirm')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
