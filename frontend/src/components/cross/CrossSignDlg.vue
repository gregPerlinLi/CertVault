<script setup lang="ts">
// Cross-sign two CAs, or ask the owner of the one that is not the user's
import type { CaRefDTO, CrossPreviewDTO } from "@api/types";
import { previewCross, requestCross, signCross } from "@api/admin/cert/cross";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { subject: initial, issuer: initialIssuer } = defineProps<{
  /** Preselected CA to be signed */
  subject?: CaRefDTO;
  /** Preselected signing CA, to renew a cross certificate */
  issuer?: CaRefDTO;
}>();

// Emits
const emits = defineEmits<{ success: [] }>();

/* Services */
const { t, fmtDate, fmtNumber } = useI18n();
const { success, error } = useNotify();
const uid = useId();

/* Reactive */
const subject = ref<CaRefDTO | null>(null);
const issuer = ref<CaRefDTO | null>(null);
const expiry = ref(1095);
const password = ref("");
const note = ref("");
const busy = ref(false);
const checking = ref(false);
const preview = ref<CrossPreviewDTO | null>(null);
const problem = ref<string>();

/* Computed */
const presets = [365, 1095, 1825];
const needsApproval = computed(() => !!preview.value?.approver);
const submitLabel = computed(() =>
  needsApproval.value
    ? t("cross.request")
    : preview.value?.renewable
      ? t("cross.signAgain")
      : t("cross.sign")
);
const spec = computed(() =>
  subject.value && issuer.value && expiry.value
    ? {
        subjectUuid: subject.value.uuid,
        issuerUuid: issuer.value.uuid,
        expiry: expiry.value
      }
    : null
);

/* Actions */
let run = 0;
const check = async () => {
  const id = ++run;
  if (!spec.value) {
    preview.value = null;
    problem.value = undefined;
    checking.value = false;
    return;
  }
  checking.value = true;
  try {
    const res = await previewCross(spec.value);
    if (id === run) {
      preview.value = res;
      problem.value = undefined;
    }
  } catch (err: unknown) {
    if (id === run) {
      preview.value = null;
      problem.value = (err as Error).message;
    }
  }
  if (id === run) {
    checking.value = false;
  }
};
const swap = () => {
  [subject.value, issuer.value] = [issuer.value, subject.value];
};
const onSubmit = async () => {
  if (!spec.value || !preview.value) {
    return;
  }
  busy.value = true;
  const params = { ...spec.value, renewal: preview.value.renewable };
  try {
    if (needsApproval.value) {
      await requestCross({ ...params, note: note.value || undefined });
      success(t("cross.requested", { name: preview.value.approver ?? "" }));
    } else {
      await signCross({ ...params, password: password.value });
      success(t("cross.signed"));
    }
    emits("success");
    visible.value = false;
  } catch (err: unknown) {
    error((err as Error).message, t("cross.failed"));
  }
  password.value = "";
  busy.value = false;
};

/* Watches */
watchDebounced(spec, check, { debounce: 300 });
watch(visible, (open) => {
  if (open) {
    subject.value = initial ?? null;
    issuer.value = initialIssuer ?? null;
    expiry.value = 1095;
    note.value = "";
    password.value = "";
    preview.value = null;
    problem.value = undefined;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-arrow-right-arrow-left"
    width="36rem"
    :closable="!busy"
    :subtitle="t('cross.dlgSubtitle')"
    :title="t('cross.dlgTitle')">
    <form
      :id="`${uid}-form`"
      class="flex flex-col gap-4"
      @submit.prevent="onSubmit">
      <Field
        :for="`${uid}-issuer`"
        :hint="t('cross.issuerHint')"
        :label="t('cross.issuer')">
        <SelectCrossCa
          v-model="issuer"
          :exclude="subject?.uuid"
          :input-id="`${uid}-issuer`" />
      </Field>
      <Button
        class="-my-2 self-center"
        icon="pi pi-arrow-right-arrow-left rotate-90"
        severity="secondary"
        size="small"
        variant="text"
        :disabled="!subject && !issuer"
        :label="t('cross.swap')"
        @click="swap"></Button>
      <Field
        :for="`${uid}-subject`"
        :hint="t('cross.subjectHint')"
        :label="t('cross.subject')">
        <SelectCrossCa
          v-model="subject"
          :exclude="issuer?.uuid"
          :input-id="`${uid}-subject`" />
      </Field>
      <Field :for="`${uid}-expiry`" :label="t('cross.expiry')">
        <InputNumber
          v-model="expiry"
          :input-id="`${uid}-expiry`"
          :max="7300"
          :min="1"
          :suffix="t('common.daysSuffix')"
          show-buttons />
        <div class="flex flex-wrap gap-2 mt-2">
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
      </Field>

      <!-- What it does, or why it cannot be done -->
      <Collapse class="-mt-4" :open="!!(preview || problem)">
        <Transition mode="out-in" name="swap">
          <p
            v-if="problem"
            :key="problem"
            class="flex gap-2 items-start pt-4 text-danger text-sm"
            role="alert">
            <i class="mt-0.5 pi pi-times-circle" aria-hidden="true"></i>
            {{ problem }}
          </p>
          <div
            v-else-if="preview"
            :key="`${preview.subject.uuid}:${preview.issuer.uuid}`"
            class="flex flex-col gap-3 pt-4 transition-opacity"
            :class="{ 'opacity-60': checking }">
            <CrossEffect
              :issuer="preview.issuerRoot"
              :subject="preview.subject.comment" />
            <ul class="facts text-ink-muted text-sm">
              <li>
                {{ t("cross.until", { date: fmtDate(preview.notAfter) }) }}
              </li>
              <li>
                {{
                  t("cross.affected", {
                    cas: fmtNumber(preview.subCas),
                    certs: fmtNumber(preview.certs)
                  })
                }}
              </li>
              <li v-if="preview.renewable">{{ t("cross.replaces") }}</li>
              <li v-if="preview.appleUnsupported" class="text-warn">
                {{ t("cross.apple") }}
              </li>
            </ul>
            <Field
              v-if="needsApproval"
              :for="`${uid}-note`"
              :hint="t('cross.approvalHint', { name: preview.approver ?? '' })"
              :label="t('cross.note')">
              <Textarea
                :id="`${uid}-note`"
                v-model="note"
                class="w-full"
                maxlength="500"
                rows="2"
                auto-resize />
            </Field>
            <Field
              v-else
              :for="`${uid}-password`"
              :label="t('exportDlg.password')"
              required>
              <Password
                v-model="password"
                input-class="w-full"
                :feedback="false"
                :input-id="`${uid}-password`"
                :input-props="{ autocomplete: 'current-password' }"
                fluid
                toggle-mask />
            </Field>
          </div>
        </Transition>
      </Collapse>
    </form>
    <template #footer>
      <Button
        severity="secondary"
        variant="text"
        :disabled="busy"
        :label="t('common.cancel')"
        @click="visible = false"></Button>
      <SwapButton
        type="submit"
        :disabled="!preview || checking || (!needsApproval && !password)"
        :form="`${uid}-form`"
        :label="submitLabel"
        :loading="busy" />
    </template>
  </GlassDialog>
</template>

<style scoped>
.facts {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  padding-left: 1.125rem;
  list-style: disc;
}
</style>
