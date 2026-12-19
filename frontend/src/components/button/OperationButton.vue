<script setup lang="ts">
import type { ButtonProps } from "primevue/button";

// Properties
defineProps<{
  icon: string;
  label: string;
  severity?: ButtonProps["severity"];
  /** The action it started is running */
  loading?: boolean;
}>();
</script>

<template>
  <Button
    v-tooltip.top="{ value: label, class: 'text-sm' }"
    class="h-8 w-8"
    size="small"
    variant="text"
    :aria-busy="loading || undefined"
    :aria-label="label"
    :disabled="loading"
    :icon="`pi ${icon}`"
    :loading="loading"
    :severity="severity ?? 'secondary'"
    rounded></Button>
</template>
