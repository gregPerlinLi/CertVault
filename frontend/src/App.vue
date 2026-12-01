<script setup lang="ts">
import { useCommonStore } from "@stores/common";

/* Stores */
const { initialized } = useCommonStore();

/* Services */
const { t } = useI18n();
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

  <!-- Initialization loader -->
  <Transition name="fade">
    <div
      v-if="!initialized"
      class="fixed flex inset-0 items-center justify-center z-[1000]"
      style="background: var(--sky-base)">
      <img
        class="h-12 loader-pulse w-12"
        alt=""
        draggable="false"
        src="/favicon.svg" />
    </div>
  </Transition>
</template>

<style scoped>
@keyframes pulse-soft {
  50% {
    opacity: 0.45;
    transform: scale(0.94);
  }
}
.loader-pulse {
  animation: pulse-soft 1.4s var(--ease-out) infinite;
}
</style>
