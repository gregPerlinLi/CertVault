<script setup lang="ts">
// Answer a cross-signing request, or sign one that was approved
import type { CrossRequestDTO } from "@api/types";
import { decideCrossRequest, signCrossRequest } from "@api/admin/cert/cross";

/* Models */
const visible = defineModel<boolean>("visible");

// Properties
const { request, mode } = defineProps<{
  request?: CrossRequestDTO;
  mode: "approve" | "reject" | "sign";
}>();

// Emits
const emits = defineEmits<{ success: [] }>();

/* Services */
const { t } = useI18n();
const { success, error } = useNotify();
const uid = useId();

/* Reactive */
const text = ref("");
const busy = ref(false);

/* Actions */
const onSubmit = async () => {
  if (!request) {
    return;
  }
  busy.value = true;
  try {
    if (mode === "sign") {
      await signCrossRequest({ uuid: request.uuid, password: text.value });
      success(t("cross.signed"));
    } else {
      await decideCrossRequest({
        uuid: request.uuid,
        approve: mode === "approve",
        note: text.value || undefined
      });
      success(t(`cross.decided.${mode}`));
    }
    emits("success");
    visible.value = false;
  } catch (err: unknown) {
    error((err as Error).message, t("cross.failed"));
  }
  if (mode === "sign") {
    text.value = "";
  }
  busy.value = false;
};
watch(visible, (open) => {
  if (open) {
    text.value = "";
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    width="32rem"
    :closable="!busy"
    :icon="mode === 'reject' ? 'pi-times' : 'pi-check'"
    :title="t(`cross.modes.${mode}`)"
    :tone="mode === 'reject' ? 'danger' : 'accent'">
    <form
      v-if="request"
      :id="`${uid}-form`"
      class="flex flex-col gap-4"
      @submit.prevent="onSubmit">
      <CrossEffect
        :issuer="request.issuer?.comment ?? '—'"
        :subject="request.subject?.comment ?? '—'" />
      <dl class="flex flex-col gap-1.5 text-sm">
        <div class="flex gap-3">
          <dt class="shrink-0 text-ink-muted w-24">
            {{ t("cross.col.requester") }}
          </dt>
          <dd class="text-ink">{{ request.requestedBy }}</dd>
        </div>
        <div class="flex gap-3">
          <dt class="shrink-0 text-ink-muted w-24">{{ t("cross.expiry") }}</dt>
          <dd class="num text-ink">
            {{ t("common.days", { n: request.expiry }) }}
          </dd>
        </div>
        <div v-if="request.note" class="flex gap-3">
          <dt class="shrink-0 text-ink-muted w-24">{{ t("cross.note") }}</dt>
          <dd class="break-words min-w-0 text-ink whitespace-pre-line">
            {{ request.note }}
          </dd>
        </div>
      </dl>
      <p v-if="mode === 'approve'" class="text-ink-muted text-sm">
        {{ t("cross.approveHint") }}
      </p>
      <Field
        v-if="mode === 'sign'"
        :for="`${uid}-password`"
        :label="t('exportDlg.password')"
        required>
        <Password
          v-model="text"
          input-class="w-full"
          :feedback="false"
          :input-id="`${uid}-password`"
          :input-props="{ autocomplete: 'current-password' }"
          fluid
          toggle-mask />
      </Field>
      <Field v-else :for="`${uid}-note`" :label="t('cross.decisionNote')">
        <Textarea
          :id="`${uid}-note`"
          v-model="text"
          class="w-full"
          maxlength="500"
          rows="2"
          auto-resize />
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
        :disabled="mode === 'sign' && !text"
        :form="`${uid}-form`"
        :label="t(`cross.actions.${mode}`)"
        :loading="busy"
        :severity="mode === 'reject' ? 'danger' : undefined"></Button>
    </template>
  </GlassDialog>
</template>
