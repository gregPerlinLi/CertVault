<script setup lang="ts">
// Says in one sentence what a cross-signing does; the direction is easy to get wrong
defineProps<{ subject: string; issuer: string }>();
const { t } = useI18n();
</script>

<template>
  <div class="effect well" role="note">
    <div class="effect-row" aria-hidden="true">
      <span class="truncate">{{ issuer }}</span>
      <i class="pi pi-arrow-right text-accent text-xs"></i>
      <span class="truncate">{{ subject }}</span>
    </div>
    <p class="text-ink-muted text-sm">
      {{ t("cross.effect", { subject, issuer }) }}
    </p>
  </div>
</template>

<style scoped>
.effect {
  display: flex;
  flex-direction: column;
  gap: 0.375rem;
  padding: 0.75rem 1rem;
}
.effect-row {
  display: flex;
  gap: 0.625rem;
  align-items: center;
  font-size: 0.875rem;
  font-weight: 600;
  color: var(--ink);
}
</style>
