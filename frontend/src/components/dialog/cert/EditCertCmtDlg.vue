<script setup lang="ts">
import type { CaInfoDTO, CertInfoDTO } from "@api/types";
import { updateCaComment } from "@api/admin/cert/ca";
import { updateSslCertComment } from "@api/user/cert/ssl";

/* Models */
const visible = defineModel<boolean>("visible");

// Emits
const emits = defineEmits<{ success: [] }>();

// Properties
const { variant, data } = defineProps<{
  variant: "ca" | "ssl";
  data?: CaInfoDTO | CertInfoDTO;
}>();

/* Services */
const { t } = useI18n();
const { success, info, warn, error, remove } = useNotify();

/* Reactive */
const busy = ref(false);
const invalid = ref(false);
const comment = ref("");

/* Computed */
const updCertCmtFn = computed(() =>
  variant === "ca" ? updateCaComment : updateSslCertComment
);

/* Actions */
const onSubmit = async () => {
  invalid.value = false;
  const value = comment.value.trim();

  if (value === data!.comment) {
    invalid.value = true;
    warn(t("common.noChanges"));
    return;
  }
  if (value.length === 0) {
    invalid.value = true;
    warn(t("comment.required"));
    return;
  }

  busy.value = true;
  const msg = info(t("comment.progress"));

  try {
    await updCertCmtFn.value({ uuid: data!.uuid, comment: value });
    emits("success");
    visible.value = false;
    success(t("comment.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("comment.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watch */
watch(visible, (v) => {
  if (v) {
    comment.value = data?.comment ?? "";
  } else {
    busy.value = false;
    invalid.value = false;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-pen-to-square"
    width="30rem"
    :closable="!busy"
    :subtitle="data?.uuid"
    :title="variant === 'ca' ? t('comment.titleCa') : t('comment.titleSsl')">
    <form id="comment-form" @submit.prevent="onSubmit">
      <Field for="cert-comment" required :label="t('comment.label')">
        <InputText
          id="cert-comment"
          v-model="comment"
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
        form="comment-form"
        type="submit"
        :label="t('common.save')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
