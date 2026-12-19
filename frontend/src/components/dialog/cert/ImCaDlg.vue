<script setup lang="ts">
import { importCa } from "@api/admin/cert/ca";

/* Models */
const visible = defineModel<boolean>("visible");

// Emits
const emits = defineEmits<{ success: [] }>();

/* Services */
const { t } = useI18n();
const { success, info, warn, error, remove } = useNotify();

/* Reactive */
const busy = ref(false);
const invalid = ref(false);
const comment = ref("");
const files = reactive({
  cert: { name: null as string | null, data: undefined as string | undefined },
  key: { name: null as string | null, data: undefined as string | undefined }
});

/* Actions */
const readFile = (slot: "cert" | "key", ev: Event) => {
  const input = ev.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) {
    return;
  }
  const reader = new FileReader();
  reader.onload = () => {
    files[slot].data = window.btoa(reader.result as string);
    files[slot].name = file.name;
  };
  reader.readAsText(file);
  input.value = "";
};

const onSubmit = async () => {
  invalid.value = false;

  if (files.cert.data === undefined) {
    warn(t("importCa.certMissing"));
    return;
  }
  if (files.key.data === undefined) {
    warn(t("importCa.keyMissing"));
    return;
  }
  const value = comment.value.trim();
  if (value.length === 0) {
    invalid.value = true;
    warn(t("importCa.commentRequired"));
    return;
  }

  busy.value = true;
  const msg = info(t("importCa.progress"));

  try {
    await importCa({
      certificate: files.cert.data,
      privkey: files.key.data,
      comment: value
    });
    emits("success");
    visible.value = false;
    success(t("importCa.done"));
  } catch (err: unknown) {
    error((err as Error).message, t("importCa.failed"));
  }

  remove(msg);
  busy.value = false;
};

/* Watch */
watch(visible, () => {
  if (!visible.value) {
    busy.value = false;
    invalid.value = false;
    comment.value = "";
    files.cert = { name: null, data: undefined };
    files.key = { name: null, data: undefined };
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-upload"
    width="30rem"
    :closable="!busy"
    :subtitle="t('importCa.subtitle')"
    :title="t('importCa.title')">
    <form
      id="import-ca-form"
      class="flex flex-col gap-4"
      @submit.prevent="onSubmit">
      <div class="gap-3 grid grid-cols-1 sm:grid-cols-2">
        <label
          v-for="slot in ['cert', 'key'] as const"
          :key="slot"
          class="drop"
          :data-filled="files[slot].data !== undefined || undefined">
          <input
            accept=".pem,.crt,.key"
            class="sr-only"
            type="file"
            :disabled="busy"
            @change="readFile(slot, $event)" />
          <span class="drop-icon">
            <Transition mode="out-in" name="pop">
              <i
                :key="files[slot].data !== undefined ? 'done' : 'empty'"
                class="pi"
                :class="
                  files[slot].data !== undefined
                    ? 'pi-check'
                    : slot === 'cert'
                      ? 'pi-file'
                      : 'pi-key'
                "></i>
            </Transition>
          </span>
          <span class="font-semibold text-ink text-sm" required>
            {{ slot === "cert" ? t("importCa.cert") : t("importCa.key") }}
          </span>
          <Transition mode="out-in" name="swap">
            <span
              :key="files[slot].name ?? ''"
              class="max-w-full text-ink-faint text-xs truncate">
              {{ files[slot].name ?? t("importCa.choose") }}
            </span>
          </Transition>
        </label>
      </div>
      <Field for="import-comment" required :label="t('importCa.comment')">
        <InputText
          id="import-comment"
          v-model="comment"
          :invalid="invalid"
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
        form="import-ca-form"
        icon="pi pi-upload"
        type="submit"
        :label="t('importCa.submit')"
        :loading="busy"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
.drop {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.375rem;
  padding: 1rem;
  border-radius: 18px;
  border: 1.5px dashed color-mix(in srgb, var(--ink-faint), transparent 50%);
  background: var(--well);
  cursor: pointer;
  transition:
    border-color var(--dur-fast) ease,
    background-color var(--dur-fast) ease;
}
.drop:hover,
.drop:focus-within {
  border-color: var(--accent);
  background: var(--accent-soft);
}
.drop[data-filled] {
  border-style: solid;
  border-color: color-mix(in srgb, var(--success), transparent 50%);
}
.drop-icon {
  display: grid;
  place-items: center;
  width: 2rem;
  height: 2rem;
  border-radius: 11px;
  color: var(--accent);
  background: var(--accent-soft);
}
.drop-icon {
  transition:
    color var(--dur) var(--ease-out),
    background-color var(--dur) var(--ease-out);
}
.drop[data-filled] .drop-icon {
  color: var(--success);
  background: var(--success-soft);
}
.drop:focus-within {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
</style>
