<script setup lang="ts">
import type { ButtonProps } from "primevue/button";

// Properties
const { blocked } = defineProps<{
  icon: string;
  label: string;
  severity?: ButtonProps["severity"];
  /** The action it started is running */
  loading?: boolean;
  /** Why the action is not available. The button is greyed out but stays focusable, so the reason can be read */
  blocked?: string;
}>();

// Emits
const emit = defineEmits<{ click: [ev: MouseEvent] }>();

/* Services */
const { info } = useNotify();

/* Actions */
const onClick = (ev: MouseEvent) => {
  if (blocked) {
    // Touch screens have no tooltip
    info(blocked, undefined, 5000);
  } else {
    emit("click", ev);
  }
};
</script>

<template>
  <Button
    v-tooltip.top="{ value: blocked ?? label, class: 'text-sm' }"
    class="h-8 w-8"
    size="small"
    variant="text"
    :aria-busy="loading || undefined"
    :aria-disabled="blocked ? true : undefined"
    :aria-label="blocked ? `${label}: ${blocked}` : label"
    :class="{ 'cursor-not-allowed! opacity-40': blocked }"
    :disabled="loading"
    :icon="`pi ${icon}`"
    :loading="loading"
    :severity="severity ?? 'secondary'"
    rounded
    @click="onClick"></Button>
</template>
