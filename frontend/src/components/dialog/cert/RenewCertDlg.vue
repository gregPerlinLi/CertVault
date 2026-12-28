<script setup lang="ts">
import type { CaInfoDTO, CertInfoDTO } from "@api/types";
import { renewCaCert } from "@api/admin/cert/ca";
import { renewSslCert } from "@api/user/cert/ssl";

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
const { t, fmtDate } = useI18n();
const { success, info, error, remove } = useNotify();

/* Reactive */
const busy = ref(false);
const expiry = ref(30);
const revokeOld = ref(false);

/* Computed */
/** Only an SSL certificate that is still valid and not revoked can be superseded */
const canRevokeOld = computed(
  () =>
    variant === "ssl" &&
    !!data &&
    !data.revokedAt &&
    new Date(data.notAfter).getTime() > Date.now()
);
const renewCertFn = computed(() =>
  variant === "ca" ? renewCaCert : renewSslCert
);
const presets = computed(() =>
  variant === "ca" ? [365, 1825, 3650] : [30, 90, 365]
);
const newEnd = computed(() => fmtDate(Date.now() + expiry.value * 86_400_000));

/* Actions */
const onSubmit = async () => {
  busy.value = true;
  const msg = info(t("renew.progress"));
  try {
    await renewCertFn.value({
      uuid: data!.uuid,
      expiry: expiry.value,
      revokeOld: canRevokeOld.value && revokeOld.value ? true : undefined
    });

    emits("success");
    visible.value = false;
    success(t("renew.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("renew.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watch */
watch(visible, () => {
  if (!visible.value) {
    busy.value = false;
    expiry.value = 30;
    revokeOld.value = false;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-sync"
    width="28rem"
    :closable="!busy"
    :subtitle="data?.comment"
    :title="variant === 'ca' ? t('renew.titleCa') : t('renew.titleSsl')">
    <form
      id="renew-form"
      class="flex flex-col gap-4"
      @submit.prevent="onSubmit">
      <div
        class="flex gap-4 items-center justify-between num text-sm well px-4 py-3">
        <span class="text-ink-muted">{{ t("info.notAfter") }}</span>
        <span class="flex gap-2 items-center">
          <span class="line-through text-ink-faint">{{
            fmtDate(data?.notAfter)
          }}</span>
          <i class="pi pi-arrow-right text-accent text-xs"></i>
          <Transition mode="out-in" name="swap">
            <span :key="newEnd" class="font-semibold num text-ink">{{
              newEnd
            }}</span>
          </Transition>
        </span>
      </div>
      <Field
        for="renew-expiry"
        required
        :hint="t('renew.hint')"
        :label="t('renew.label')">
        <InputNumber
          v-model="expiry"
          input-id="renew-expiry"
          :max="variant === 'ca' ? 7300 : 365"
          :min="1"
          :suffix="t('common.daysSuffix')"
          required
          show-buttons />
      </Field>
      <div class="flex flex-wrap gap-2">
        <Button
          v-for="p in presets"
          :key="p"
          size="small"
          :label="t('common.days', { n: p })"
          :severity="expiry === p ? 'primary' : 'secondary'"
          :variant="expiry === p ? undefined : 'outlined'"
          rounded
          @click="expiry = p"></Button>
      </div>
      <label
        v-if="canRevokeOld"
        class="cursor-pointer flex gap-2 items-start text-sm"
        for="renew-revoke-old">
        <Checkbox v-model="revokeOld" binary input-id="renew-revoke-old" />
        <span class="flex flex-col">
          <span class="text-ink">{{ t("renew.revokeOld") }}</span>
          <span class="text-ink-faint text-xs">{{
            t("renew.revokeOldHint")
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
        form="renew-form"
        icon="pi pi-sync"
        type="submit"
        :label="t('renew.submit')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
