<script setup lang="ts">
// Switches PFX export to older algorithms that legacy systems can import
const model = defineModel<boolean>({ default: false });
defineProps<{ inputId: string }>();

/* Services */
const { t } = useI18n();
</script>

<template>
  <div class="compat" :data-on="model || undefined">
    <div class="flex gap-3 items-start justify-between">
      <label
        class="cursor-pointer flex flex-col gap-0.5 min-w-0"
        :for="inputId">
        <span class="font-medium text-ink text-sm">{{
          t("pfxCompat.label")
        }}</span>
        <span :id="`${inputId}-desc`" class="text-ink-muted text-xs">
          {{ t("pfxCompat.desc") }}
        </span>
      </label>
      <ToggleSwitch
        v-model="model"
        class="shrink-0"
        :aria-describedby="`${inputId}-desc`"
        :input-id="inputId" />
    </div>
    <p
      v-if="model"
      class="flex gap-2 items-start mt-2 text-warn text-xs"
      role="note">
      <i class="mt-0.5 pi pi-exclamation-triangle" aria-hidden="true"></i>
      {{ t("pfxCompat.warn") }}
    </p>
  </div>
</template>

<style scoped>
.compat {
  padding: 0.75rem 0.875rem;
  border-radius: 14px;
  background: var(--well);
  border: 1px solid var(--hairline);
  transition: border-color var(--dur-fast) ease;
}
.compat[data-on] {
  border-color: color-mix(in srgb, var(--warn), transparent 60%);
}
</style>
