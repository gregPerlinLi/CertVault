<script setup lang="ts">
// An image: an https address, or a small upload kept as data URL
const MAX_BYTES = 40 * 1024;
const TYPES = ["image/png", "image/jpeg", "image/svg+xml", "image/webp"];

/* Models */
const value = defineModel<string>({ required: true });

// Properties
defineProps<{
  inputId: string;
  disabled?: boolean;
  /** Shown while there is none */
  fallback?: string;
  describedby?: string;
}>();

/* Services */
const { t } = useI18n();
const { warn } = useNotify();
const refFile = useTemplateRef<HTMLInputElement>("file");

/* Computed */
const uploaded = computed(() => value.value.startsWith("data:"));

/* Actions */
const onFile = (ev: Event) => {
  const input = ev.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = "";
  if (!file) {
    return;
  }
  if (!TYPES.includes(file.type)) {
    warn(t("logo.wrongType"));
    return;
  }
  if (file.size > MAX_BYTES) {
    warn(t("logo.tooLarge"));
    return;
  }
  const reader = new FileReader();
  reader.onload = () => (value.value = String(reader.result));
  reader.readAsDataURL(file);
};
</script>

<template>
  <div class="flex gap-2 items-center w-full">
    <span class="preview" aria-hidden="true">
      <img v-if="value || fallback" alt="" :src="value || fallback" />
      <i v-else class="pi pi-image text-ink-faint"></i>
    </span>
    <InputText
      :id="inputId"
      class="flex-1 min-w-0"
      placeholder="https://"
      spellcheck="false"
      :aria-describedby="describedby"
      :disabled="disabled || uploaded"
      :model-value="uploaded ? t('logo.uploaded') : value"
      @update:model-value="(v) => (value = (v ?? '').trim())" />
    <Button
      v-if="value"
      class="shrink-0"
      icon="pi pi-times"
      severity="secondary"
      type="button"
      variant="text"
      :aria-label="t('logo.remove')"
      :disabled="disabled"
      @click="value = ''"></Button>
    <Button
      class="shrink-0"
      severity="secondary"
      type="button"
      variant="outlined"
      :disabled="disabled"
      :label="t('logo.upload')"
      @click="refFile?.click()"></Button>
    <input
      ref="file"
      class="hidden"
      type="file"
      :accept="TYPES.join()"
      @change="onFile" />
  </div>
</template>

<style scoped>
.preview {
  display: grid;
  place-items: center;
  flex-shrink: 0;
  width: 2.5rem;
  height: 2.5rem;
  border-radius: 10px;
  border: 1px solid var(--hairline);
  background: var(--well);
}
.preview img {
  max-width: 1.5rem;
  max-height: 1.5rem;
}
</style>
