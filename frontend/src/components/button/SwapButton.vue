<script setup lang="ts">
// A PrimeVue Button whose label animates when it changes (counts, a mode). All other Button props and
// listeners pass through.
defineOptions({ inheritAttrs: false });

const {
  label,
  icon,
  loading = false
} = defineProps<{
  label: string;
  /** PrimeIcons classes, e.g. "pi pi-link" */
  icon?: string;
  loading?: boolean;
}>();
</script>

<template>
  <Button v-bind="$attrs" :aria-label="label" :loading="loading">
    <template #default>
      <i
        v-if="loading"
        class="p-button-icon p-button-icon-left p-button-loading-icon pi pi-spin pi-spinner"
        aria-hidden="true"></i>
      <i
        v-else-if="icon"
        class="p-button-icon p-button-icon-left"
        :class="icon"
        aria-hidden="true"></i>
      <span class="p-button-label" aria-hidden="true">
        <Transition mode="out-in" name="swap">
          <span :key="label">{{ label }}</span>
        </Transition>
      </span>
    </template>
  </Button>
</template>
