<script setup lang="ts">
import type { ButtonProps } from "primevue/button";

// Properties
defineProps<{
  icon: string;
  label: string;
  severity?: ButtonProps["severity"];
}>();
</script>

<template>
  <Button
    v-tooltip.top="{ value: label, class: 'text-sm' }"
    class="h-8 w-8"
    size="small"
    variant="text"
    :aria-label="label"
    :icon="`pi ${icon}`"
    :severity="severity ?? 'secondary'"
    rounded></Button>
</template>
