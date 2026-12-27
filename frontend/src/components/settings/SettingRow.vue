<script setup lang="ts">
// One system setting: what it does, the control for its type, and the way back to the environment variable
import type { SystemSettingDTO } from "@api/types";
import { DEFAULT_LOGO } from "@/composables/branding";
import {
  DURATION_UNITS,
  parseDuration,
  settingProblem,
  settingText
} from "@utils/settings";

/* Models */
/** The value being edited; null goes back to the environment */
const draft = defineModel<string | null>({ required: true });

// Properties
const { setting } = defineProps<{
  setting: SystemSettingDTO;
  dirty: boolean;
  disabled?: boolean;
}>();

/* Services */
const { t, fmtDateTime } = useI18n();
const uid = useId();

/* Computed */
const value = computed(() => draft.value ?? setting.defaultValue);
const fromEnv = computed(() =>
  draft.value === null
    ? true
    : !setting.overridden && draft.value === setting.value
);
const duration = computed(() => parseDuration(value.value));
const units = computed(() =>
  DURATION_UNITS.map((unit) => ({
    value: unit,
    label: t(`settings.units.${unit}`)
  }))
);
const problem = computed(() => settingProblem(setting, value.value, t));
const text = computed(() => settingText(setting.key));
const envValue = computed(() => {
  const v = setting.defaultValue;
  if (setting.type === "BOOLEAN") {
    return t(v === "true" ? "settings.on" : "settings.off");
  }
  if (setting.type === "IMAGE" && (v === "" || v.startsWith("data:"))) {
    return t(v === "" ? "logo.builtIn" : "logo.uploaded");
  }
  return v || t("settings.empty");
});

/* Actions */
const setAmount = (n: number | null) =>
  (draft.value = `${n ?? ""}${duration.value.unit}`);
const setUnit = (unit: string) =>
  (draft.value = `${duration.value.amount ?? ""}${unit}`);
</script>

<template>
  <div class="setting" :data-dirty="dirty || undefined">
    <div class="flex flex-col gap-0.5 min-w-0">
      <div class="flex flex-wrap gap-x-2 gap-y-1 items-center">
        <label class="font-medium text-ink text-sm" :for="uid">{{
          t(text.label)
        }}</label>
        <Transition mode="out-in" name="swap">
          <StatusPill
            v-if="dirty"
            key="dirty"
            tone="accent"
            :label="t('settings.unsaved')" />
          <StatusPill
            v-else-if="setting.overridden"
            key="set"
            tone="muted"
            :label="t('settings.setHere')" />
        </Transition>
      </div>
      <p :id="`${uid}-desc`" class="leading-relaxed text-ink-muted text-xs">
        {{ t(text.desc) }}
      </p>
      <p class="break-all text-[0.6875rem] text-ink-faint">
        <code class="font-code">{{ setting.env }}</code>
        <template v-if="setting.overridden && setting.updatedAt">
          ·
          {{
            t("settings.updatedBy", {
              name: setting.updatedBy ?? "—",
              date: fmtDateTime(setting.updatedAt)
            })
          }}
        </template>
      </p>
    </div>

    <div class="control">
      <div class="flex gap-2 items-center">
        <ToggleSwitch
          v-if="setting.type === 'BOOLEAN'"
          :aria-describedby="`${uid}-desc`"
          :disabled="disabled"
          :input-id="uid"
          :model-value="value === 'true'"
          @update:model-value="(on: boolean) => (draft = String(on))" />
        <InputNumber
          v-else-if="setting.type === 'INTEGER'"
          fluid
          :aria-describedby="`${uid}-desc`"
          :disabled="disabled"
          :input-id="uid"
          :invalid="!!problem"
          :min="0"
          :model-value="value === '' ? null : Number(value)"
          :use-grouping="false"
          @input="(e) => (draft = String(e.value ?? ''))" />
        <template v-else-if="setting.type === 'DURATION'">
          <InputNumber
            class="flex-1 min-w-0"
            fluid
            :aria-describedby="`${uid}-desc`"
            :disabled="disabled"
            :input-id="uid"
            :invalid="!!problem"
            :min="0"
            :model-value="duration.amount"
            :use-grouping="false"
            @input="(e) => setAmount(e.value as number | null)" />
          <Select
            class="shrink-0 w-28"
            option-label="label"
            option-value="value"
            :aria-label="t('settings.unit')"
            :disabled="disabled"
            :model-value="duration.unit"
            :options="units"
            @update:model-value="setUnit" />
        </template>
        <LogoField
          v-else-if="setting.type === 'IMAGE'"
          :describedby="`${uid}-desc`"
          :disabled="disabled"
          :fallback="DEFAULT_LOGO"
          :input-id="uid"
          :model-value="value"
          @update:model-value="(v) => (draft = v)" />
        <InputText
          v-else
          :id="uid"
          autocomplete="off"
          class="font-code text-sm w-full"
          :aria-describedby="`${uid}-desc`"
          :disabled="disabled"
          :invalid="!!problem"
          :model-value="value"
          :placeholder="t('settings.empty')"
          spellcheck="false"
          @update:model-value="(v) => (draft = v ?? '')" />
      </div>
      <Collapse :open="!!problem || !fromEnv">
        <p v-if="problem" class="pt-1.5 text-danger text-xs" role="alert">
          {{ problem }}
        </p>
        <button
          v-else
          class="env-reset"
          type="button"
          :disabled="disabled"
          @click="draft = null">
          <i class="pi pi-undo text-[0.625rem]" aria-hidden="true"></i>
          <span class="min-w-0 truncate">{{
            t("settings.useEnv", { value: envValue })
          }}</span>
        </button>
      </Collapse>
    </div>
  </div>
</template>

<style scoped>
.setting {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 20rem);
  gap: 0.75rem 2rem;
  align-items: center;
  padding: 0.875rem 1.25rem;
  border-top: 1px solid var(--hairline);
  transition: background-color var(--dur) var(--ease-out);
}
.setting[data-dirty] {
  background: var(--accent-soft);
}
.control {
  min-width: 0;
}
.env-reset {
  display: inline-flex;
  gap: 0.375rem;
  align-items: center;
  max-width: 100%;
  margin-top: 0.375rem;
  border-radius: 6px;
  font-size: 0.75rem;
  color: var(--accent);
  cursor: pointer;
}
.env-reset:hover {
  text-decoration: underline;
}
.env-reset:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
@media (max-width: 640px) {
  .setting {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
