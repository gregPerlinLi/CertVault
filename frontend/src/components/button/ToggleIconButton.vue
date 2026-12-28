<script setup lang="ts">
// A round text button whose icon or short text turns over when it changes (theme, language)
defineOptions({ inheritAttrs: false });

const { icon, text } = defineProps<{
  /** PrimeIcons class, e.g. "pi-sun" */
  icon?: string;
  /** Short text instead of an icon, e.g. "EN" */
  text?: string;
}>();
</script>

<template>
  <Button v-bind="$attrs" severity="secondary" variant="text" rounded>
    <template #default>
      <Transition mode="out-in" name="turn">
        <i
          v-if="icon"
          :key="icon"
          class="pi"
          :class="icon"
          aria-hidden="true"></i>
        <span
          v-else
          :key="text"
          class="font-semibold text-sm"
          aria-hidden="true"
          >{{ text }}</span
        >
      </Transition>
    </template>
  </Button>
</template>

<style scoped>
.turn-enter-active,
.turn-leave-active {
  transition:
    opacity var(--dur-fast) var(--ease-out),
    transform var(--dur) var(--ease-out);
}
.turn-enter-from {
  opacity: 0;
  transform: rotate(-90deg) scale(0.6);
}
.turn-leave-to {
  opacity: 0;
  transform: rotate(90deg) scale(0.6);
}
span.turn-enter-from {
  transform: translateY(6px);
}
span.turn-leave-to {
  transform: translateY(-6px);
}
</style>
