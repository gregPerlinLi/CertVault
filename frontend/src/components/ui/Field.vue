<script setup lang="ts">
defineProps<{
  label: string;
  for?: string;
  hint?: string;
  /** Shown instead of the hint, announced to assistive technology */
  error?: string;
  /** id of the error message, for aria-describedby on the input */
  errorId?: string;
  required?: boolean;
}>();
</script>

<template>
  <div class="flex flex-col min-w-0">
    <label class="mb-1.5" :for="$props.for" :required="required || undefined">{{
      label
    }}</label>
    <slot></slot>
    <!-- The hint and the error replace each other in place; the spacing collapses with them -->
    <Collapse class="field-note" :open="!!(error || hint)">
      <Transition mode="out-in" name="swap">
        <p
          v-if="error"
          :id="errorId"
          :key="`e:${error}`"
          class="flex gap-1.5 items-center pt-1.5 text-danger text-xs"
          role="alert">
          <i class="pi pi-times-circle" aria-hidden="true"></i>
          {{ error }}
        </p>
        <p
          v-else-if="hint"
          :key="`h:${hint}`"
          class="leading-relaxed pt-1.5 text-ink-faint text-xs">
          {{ hint }}
        </p>
      </Transition>
    </Collapse>
  </div>
</template>
