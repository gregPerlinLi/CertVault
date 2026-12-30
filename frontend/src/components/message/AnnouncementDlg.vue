<script setup lang="ts">
// A message to every user
import { sendAnnouncement } from "@api/superadmin/announcement";

/* Models */
const visible = defineModel<boolean>("visible");

// Emits
const emit = defineEmits<{ success: [] }>();

/* Services */
const { t } = useI18n();
const { success, error } = useNotify();
const uid = useId();

/* Reactive */
const title = ref("");
const body = ref("");
const busy = ref(false);

/* Actions */
const onSubmit = async () => {
  if (busy.value || !title.value.trim()) {
    return;
  }
  busy.value = true;
  try {
    await sendAnnouncement({ title: title.value, body: body.value });
    success(t("messages.announced"));
    emit("success");
    visible.value = false;
    title.value = "";
    body.value = "";
  } catch (err: unknown) {
    error((err as Error).message, t("messages.announceFailed"));
  }
  busy.value = false;
};
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-megaphone"
    :closable="!busy"
    :subtitle="t('messages.announceDesc')"
    :title="t('messages.announce')">
    <form
      :id="`${uid}-form`"
      class="flex flex-col gap-4"
      @submit.prevent="onSubmit">
      <Field
        :for="`${uid}-title`"
        :label="t('messages.announceTitle')"
        required>
        <InputText
          :id="`${uid}-title`"
          v-model="title"
          class="w-full"
          maxlength="100"
          required
          :disabled="busy" />
      </Field>
      <Field :for="`${uid}-body`" :label="t('messages.announceBody')">
        <Textarea
          :id="`${uid}-body`"
          v-model="body"
          class="w-full"
          maxlength="2000"
          rows="5"
          auto-resize
          :disabled="busy" />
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
        icon="pi pi-send"
        type="submit"
        :disabled="!title.trim()"
        :form="`${uid}-form`"
        :label="t('messages.announceSend')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>
