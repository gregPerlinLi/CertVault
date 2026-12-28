<script setup lang="ts">
import type { CaInfoDTO, CertInfoDTO, RevocationReason } from "@api/types";
import { revokeCaCert } from "@api/admin/cert/ca";
import { revokeSslCert } from "@api/user/cert/ssl";
import { revocationReasonKey } from "@utils/cert";
import type { MessageKey } from "@/composables/i18n";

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
const { success, info, error, remove } = useNotify();
const { isUser } = useUserStore();

/* Reactive */
const busy = ref(false);
const reason = ref<RevocationReason>(0);
const invalidityDate = ref<Date | null>(null);
const allVersions = ref(false);
const confirmText = ref("");

/* Computed */
const reasons = computed(() => {
  const list: RevocationReason[] =
    variant === "ca" ? [0, 1, 2, 3, 4, 5, 9] : [0, 1, 3, 4, 5, 9];
  // privilegeWithdrawn is for administrators (CA/B BR 7.2.2)
  return list
    .filter((r) => r !== 9 || !isUser.value)
    .map((value) => ({
      value,
      label: t(revocationReasonKey(value)),
      hint: t(`revoke.reasonHints.r${value}` as MessageKey)
    }));
});
const compromise = computed(() => reason.value === 1 || reason.value === 2);
/** CA revocation and key compromise are serious enough to ask for the name */
const needsConfirm = computed(() => variant === "ca" || compromise.value);
const confirmed = computed(
  () => !needsConfirm.value || confirmText.value.trim() === data?.comment
);

/* Actions */
const onSubmit = async () => {
  if (!data || !confirmed.value) {
    return;
  }
  busy.value = true;
  const msg = info(t("revoke.progress"));
  try {
    const params = {
      uuid: data.uuid,
      reason: reason.value,
      invalidityDate:
        compromise.value && invalidityDate.value
          ? invalidityDate.value.toISOString()
          : undefined
    };
    const serials =
      variant === "ca"
        ? await revokeCaCert(params)
        : await revokeSslCert({ ...params, allVersions: allVersions.value });
    emits("success");
    visible.value = false;
    success(t("revoke.done", { n: serials.length }));
  } catch (err: unknown) {
    error((err as Error).message, t("revoke.failed"));
  }
  remove(msg);
  busy.value = false;
};

/* Watch */
watch(visible, () => {
  if (!visible.value) {
    busy.value = false;
    reason.value = 0;
    invalidityDate.value = null;
    allVersions.value = false;
    confirmText.value = "";
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-ban"
    tone="danger"
    width="34rem"
    :closable="!busy"
    :subtitle="data?.comment"
    :title="variant === 'ca' ? t('revoke.titleCa') : t('revoke.titleSsl')">
    <form
      id="revoke-form"
      class="flex flex-col gap-4"
      @submit.prevent="onSubmit">
      <p class="revoke-note text-sm" role="note">
        <i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
        <span>{{
          variant === "ca" ? t("revoke.noteCa") : t("revoke.noteSsl")
        }}</span>
      </p>

      <fieldset class="flex flex-col gap-2">
        <legend class="font-medium mb-1 text-ink text-sm">
          {{ t("revoke.reason") }}
        </legend>
        <div class="gap-2 grid grid-cols-1 sm:grid-cols-2">
          <label
            v-for="r in reasons"
            :key="r.value"
            class="reason-opt"
            :data-checked="reason === r.value || undefined">
            <RadioButton
              v-model="reason"
              :input-id="`revoke-reason-${r.value}`"
              name="revoke-reason"
              :value="r.value" />
            <span class="flex flex-col min-w-0">
              <span class="font-medium text-ink text-sm">{{ r.label }}</span>
              <span class="text-ink-faint text-xs">{{ r.hint }}</span>
            </span>
          </label>
        </div>
      </fieldset>

      <!-- Each block brings its own spacing, so closed ones leave no gap -->
      <Collapse class="-mt-4" :open="compromise">
        <div class="pt-4">
          <Field
            for="revoke-invalidity"
            :hint="t('revoke.invalidityHint')"
            :label="t('revoke.invalidityDate')">
            <DatePicker
              v-model="invalidityDate"
              class="w-full"
              hour-format="24"
              input-id="revoke-invalidity"
              :max-date="new Date()"
              show-icon
              show-time />
          </Field>
        </div>
      </Collapse>

      <Transition v-if="variant === 'ssl'" mode="out-in" name="fade">
        <p v-if="compromise" key="forced" class="text-ink-muted text-xs">
          {{ t("revoke.allVersionsForced") }}
        </p>
        <label
          v-else
          key="choice"
          class="cursor-pointer flex gap-2 items-start text-sm"
          for="revoke-all">
          <Checkbox v-model="allVersions" binary input-id="revoke-all" />
          <span class="flex flex-col">
            <span class="text-ink">{{ t("revoke.allVersions") }}</span>
            <span class="text-ink-faint text-xs">{{
              t("revoke.allVersionsHint")
            }}</span>
          </span>
        </label>
      </Transition>

      <Collapse class="-mt-4" :open="needsConfirm">
        <div class="pt-4">
          <Field
            for="revoke-confirm"
            :hint="t('revoke.confirmHint', { name: data?.comment ?? '' })"
            :label="t('revoke.confirm')">
            <InputText
              id="revoke-confirm"
              v-model="confirmText"
              autocomplete="off"
              :disabled="busy"
              :placeholder="data?.comment" />
          </Field>
        </div>
      </Collapse>
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <Button
        form="revoke-form"
        icon="pi pi-ban"
        severity="danger"
        type="submit"
        :disabled="!confirmed"
        :label="t('revoke.submit')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
.revoke-note {
  display: flex;
  gap: 0.625rem;
  align-items: flex-start;
  padding: 0.75rem 0.875rem;
  border-radius: 14px;
  color: var(--ink);
  background: var(--danger-soft);
}
.revoke-note .pi {
  margin-top: 0.15rem;
  color: var(--danger);
}
.reason-opt {
  display: flex;
  gap: 0.625rem;
  align-items: flex-start;
  padding: 0.625rem 0.75rem;
  border-radius: 14px;
  border: 1px solid var(--hairline);
  background: var(--well);
  cursor: pointer;
  transition:
    border-color var(--dur-fast) ease,
    background-color var(--dur-fast) ease;
}
.reason-opt:hover {
  background: color-mix(in srgb, var(--accent-soft), transparent 50%);
}
.reason-opt[data-checked] {
  border-color: color-mix(in srgb, var(--danger), transparent 50%);
  background: var(--danger-soft);
}
.reason-opt:focus-within {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
</style>
