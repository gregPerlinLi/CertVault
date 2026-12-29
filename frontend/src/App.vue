<script setup lang="ts">
import { usePrimeVue } from "primevue/config";
import primevueZh from "@/i18n/primevue-zh";

/* Services */
const { t, locale } = useI18n();
const { config } = usePrimeVue();

/* Texts inside PrimeVue components follow the language of the web UI */
const primevueEn = { ...config.locale! };
watchImmediate(locale, (l) => {
  config.locale =
    l === "zh-CN"
      ? {
          ...primevueEn,
          ...primevueZh,
          aria: { ...primevueEn.aria, ...primevueZh.aria }
        }
      : primevueEn;
});
</script>

<template>
  <!-- Night / dawn sky behind every island -->
  <div class="sky" aria-hidden="true"></div>

  <!-- Router view -->
  <RouterView />

  <!-- Service components -->
  <ConfirmDialog
    class="glass-dialog w-[min(26rem,calc(100vw-2rem))]"
    :pt="{ root: { class: 'z-[250]' } }">
    <template #container="{ message, acceptCallback, rejectCallback }">
      <div class="flex flex-col gap-5 p-6">
        <div class="flex gap-4 items-start">
          <span
            class="bg-danger-soft flex h-11 items-center justify-center rounded-2xl shrink-0 text-danger w-11">
            <i :class="message.icon ?? 'pi pi-exclamation-triangle'"></i>
          </span>
          <div class="flex flex-col gap-1 min-w-0">
            <h2 class="font-semibold text-ink text-lg">{{ message.header }}</h2>
            <p class="text-ink-muted text-sm leading-relaxed">
              {{ message.message }}
            </p>
          </div>
        </div>
        <div class="flex gap-2 justify-end">
          <Button
            :label="message.rejectProps?.label ?? t('common.cancel')"
            severity="secondary"
            variant="text"
            @click="rejectCallback"></Button>
          <Button
            :label="message.acceptProps?.label ?? t('common.confirm')"
            :severity="message.acceptProps?.severity ?? 'danger'"
            autofocus
            @click="acceptCallback"></Button>
        </div>
      </div>
    </template>
  </ConfirmDialog>
  <Toast
    position="bottom-right"
    :pt="{
      root: { class: 'z-[500] max-w-[calc(100vw-2rem)]' },
      summary: { class: 'leading-snug' },
      detail: { class: 'leading-snug' }
    }" />
</template>
