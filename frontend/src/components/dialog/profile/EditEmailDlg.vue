<script setup lang="ts">
import { getProfile, updateProfile } from "@api/user/user";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const props = defineProps<{ value: string }>();

/* Services */
const { t } = useI18n();
const { success, info, warn, error, remove } = useNotify();

/* Stores */
const user = useUserStore();

/* Reactive */
const invalid = ref(false);
const busy = ref(false);

const draft = ref(props.value);

/* Actions */
const submit = async () => {
  invalid.value = false;

  if (draft.value.length === 0) {
    invalid.value = true;
    warn(t("profile.emailRequired"));
    return;
  }
  if (draft.value === props.value) {
    invalid.value = true;
    warn(t("common.noChanges"));
    return;
  }

  busy.value = true;
  const msg = info(t("profile.progress"));

  try {
    await updateProfile({ email: draft.value });
    const profile = await getProfile({ abort: { timeout: -1 } });
    user.update(profile);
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
  if (newValue) {
    draft.value = props.value;
  } else {
    invalid.value = false;
    busy.value = false;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-envelope"
    width="28rem"
    :closable="!busy"
    :title="t('profile.editEmail')">
    <form id="email-form" @submit.prevent="submit">
      <Field
        for="email-input"
        required
        :hint="t('profile.emailHint')"
        :label="t('profile.email')">
        <InputText
          id="email-input"
          v-model.trim="draft"
          autocomplete="email"
          type="email"
          :disabled="busy"
          :invalid="invalid"
          autofocus
          @input="invalid = false" />
      </Field>
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        form="email-form"
        type="submit"
        :label="t('common.save')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
