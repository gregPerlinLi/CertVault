<script setup lang="ts">
defineProps<{
  tone: "accent" | "warn" | "danger" | "success" | "muted";
  label: string;
  dot?: boolean;
}>();
</script>

<template>
  <span class="pill" :data-tone="tone">
    <span v-if="dot" class="dot" aria-hidden="true"></span>
    <Transition mode="out-in" name="swap">
      <span :key="label">{{ label }}</span>
    </Transition>
  </span>
</template>

<style scoped>
.pill {
  display: inline-flex;
  align-items: center;
  gap: 0.375rem;
  padding: 0.125rem 0.55rem;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 600;
  line-height: 1.25rem;
  white-space: nowrap;
  /* Tone changes (e.g. valid → revoked) blend instead of flashing */
  transition:
    color var(--dur) var(--ease-out),
    background-color var(--dur) var(--ease-out);
}
.dot {
  width: 0.4rem;
  height: 0.4rem;
  border-radius: 999px;
  background: currentColor;
}
.pill[data-tone="accent"] {
  color: var(--accent);
  background: var(--accent-soft);
}
.pill[data-tone="warn"] {
  color: var(--warn);
  background: var(--warn-soft);
}
.pill[data-tone="danger"] {
  color: var(--danger);
  background: var(--danger-soft);
}
.pill[data-tone="success"] {
  color: var(--success);
  background: var(--success-soft);
}
.pill[data-tone="muted"] {
  color: var(--ink-muted);
  background: var(--well);
}
</style>
