<script setup lang="ts">
import type { PasskeyDTO } from "@api/types";
import { renamePasskey } from "@api/user/passkey";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { passkey } = defineProps<{ passkey?: PasskeyDTO }>();

// Emits
const emits = defineEmits<{ saved: [] }>();

/* Services */
const { t } = useI18n();
const { success, error } = useNotify();
const uid = useId();

/* Reactive */
const name = ref("");
const busy = ref(false);

/* Actions */
const submit = async () => {
  if (!passkey) {
    return;
  }
  busy.value = true;
  try {
    await renamePasskey({ uuid: passkey.uuid, name: name.value });
    success(t("passkey.renamed"));
    emits("saved");
    visible.value = false;
  } catch (err: unknown) {
    error((err as Error).message, t("passkey.renameFailed"));
  }
  busy.value = false;
};

/* Watches */
watch(visible, (open) => {
  if (open) {
    name.value = passkey?.name ?? "";
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-pencil"
    width="28rem"
    :closable="!busy"
    :title="t('passkey.rename')">
    <form :id="`${uid}-form`" @submit.prevent="submit">
      <Field :for="`${uid}-name`" :label="t('passkey.name')" required>
        <InputText
          :id="`${uid}-name`"
          v-model.trim="name"
          autocomplete="off"
          maxlength="100"
          :disabled="busy"
          autofocus />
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
        type="submit"
        :disabled="!name || name === passkey?.name"
        :form="`${uid}-form`"
        :label="t('common.save')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
