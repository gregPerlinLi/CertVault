<script setup lang="ts">
// The end of an authorization: done, refused, or a request that cannot be answered
defineProps<{
  tone: "success" | "muted" | "danger";
  icon: string;
  title: string;
  body: string;
}>();
</script>

<template>
  <div class="flex flex-col gap-4 items-center py-4 text-center" role="status">
    <span class="outcome reveal-glow" :data-tone="tone" aria-hidden="true">
      <i class="pi" :class="icon"></i>
    </span>
    <div class="flex flex-col gap-1 reveal" style="--i: 1">
      <h1 class="font-semibold text-ink text-lg">{{ title }}</h1>
      <p class="max-w-sm text-ink-muted text-sm">{{ body }}</p>
    </div>
    <slot></slot>
  </div>
</template>

<style scoped>
.outcome {
  --tone: var(--ink-muted);
  display: grid;
  place-items: center;
  width: 3.25rem;
  height: 3.25rem;
  border-radius: 999px;
  font-size: 1.25rem;
  color: var(--tone);
  background: color-mix(in oklab, var(--tone) 14%, transparent);
}
.outcome[data-tone="success"] {
  --tone: var(--success);
}
.outcome[data-tone="danger"] {
  --tone: var(--danger);
}
</style>
