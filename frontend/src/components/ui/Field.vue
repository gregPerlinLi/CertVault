<script setup lang="ts">
defineProps<{
  label: string;
  for?: string;
  hint?: string;
  required?: boolean;
}>();
</script>

<template>
  <div class="flex flex-col gap-1.5 min-w-0">
    <label :for="$props.for" :required="required || undefined">{{
      label
    }}</label>
    <slot></slot>
    <p v-if="hint" class="text-ink-faint text-xs leading-relaxed">{{ hint }}</p>
  </div>
</template>
