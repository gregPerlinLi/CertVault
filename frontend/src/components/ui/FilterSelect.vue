<script setup lang="ts" generic="T extends string | number | boolean">
// Compact clearable dropdown used in table filter bars
const model = defineModel<T | null>({ default: null });

defineProps<{
  label: string;
  placeholder: string;
  options: { label: string; value: T }[];
}>();
</script>

<template>
  <Select
    v-model="model"
    class="filter-select"
    option-label="label"
    option-value="value"
    size="small"
    :aria-label="label"
    :data-active="model !== null || undefined"
    :options="options"
    :placeholder="placeholder"
    show-clear />
</template>

<style scoped>
.filter-select {
  flex: 1 1 9rem;
  min-width: 9rem;
}
@media (width >= 40rem) {
  .filter-select {
    flex: 0 0 auto;
    width: 10.5rem;
  }
}
.filter-select[data-active] {
  border-color: var(--accent);
}
</style>
