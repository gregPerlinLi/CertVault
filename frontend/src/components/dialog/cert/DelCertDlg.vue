<script setup lang="ts">
import type { CertInfoDTO } from "@api/types";
import { deleteSslCert } from "@api/user/cert/ssl";

/* Models */
const visible = defineModel<boolean>("visible");

// Emits
const emits = defineEmits<{ success: [] }>();

// Properties
const { data } = defineProps<{ data?: CertInfoDTO }>();

/* Services */
const { t } = useI18n();
const { success, info, error, remove } = useNotify();

/* Reactive */
const busy = ref(false);
const alsoRevoke = ref(true);

/* Computed */
/** Revoking only matters while the certificate could still be trusted */
const revocable = computed(
  () =>
    !!data && !data.revokedAt && new Date(data.notAfter).getTime() > Date.now()
);

/* Actions */
const onSubmit = async () => {
  if (!data) {
    return;
  }
  busy.value = true;
  const msg = info(t("cert.del.progress"));
  try {
    await deleteSslCert({
      uuid: data.uuid,
      // 5 = cessationOfOperation
      revokeReason: revocable.value && alsoRevoke.value ? 5 : undefined
    });
    emits("success");
    visible.value = false;
    success(t("cert.del.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("cert.del.failed"));
  }
  remove(msg);
  busy.value = false;
};

/* Watch */
watch(visible, () => {
  if (!visible.value) {
    busy.value = false;
    alsoRevoke.value = true;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-trash"
    tone="danger"
    width="30rem"
    :closable="!busy"
    :subtitle="data?.comment"
    :title="t('cert.del.header')">
    <form
      id="del-cert-form"
      class="flex flex-col gap-4"
      @submit.prevent="onSubmit">
      <p class="text-ink text-sm">
        {{ t("cert.del.message", { name: data?.comment ?? "" }) }}
      </p>
      <label
        v-if="revocable"
        class="cursor-pointer flex gap-2 items-start text-sm"
        for="del-also-revoke">
        <Checkbox v-model="alsoRevoke" binary input-id="del-also-revoke" />
        <span class="flex flex-col">
          <span class="text-ink">{{ t("cert.del.alsoRevoke") }}</span>
          <span class="text-ink-faint text-xs">{{
            t("cert.del.alsoRevokeHint")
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
        form="del-cert-form"
        icon="pi pi-trash"
        severity="danger"
        type="submit"
        :label="t('common.delete')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
