<script setup lang="ts">
// Expands and collapses its content smoothly: the height through a 0fr → 1fr grid row (no measuring),
// the content fading and settling in. Collapsed content stays mounted but inert, so it is skipped by
// keyboard and assistive technology. Reduced motion is handled globally in main.css.
const { open, id } = defineProps<{ open: boolean; id?: string }>();
</script>

<template>
  <div
    :id="id"
    class="disclosure"
    :data-open="open || undefined"
    :inert="!open">
    <div class="disclosure-inner">
      <div class="disclosure-content">
        <slot />
      </div>
    </div>
  </div>
</template>

<style scoped>
.disclosure {
  display: grid;
  grid-template-rows: 0fr;
  transition: grid-template-rows var(--dur) var(--ease-out);
}
.disclosure[data-open] {
  grid-template-rows: 1fr;
}
.disclosure-inner {
  min-height: 0;
  overflow: hidden;
  /* Room for focus rings of full-width content, which the clipping would cut off at the sides */
  margin-inline: -4px;
  padding-inline: 4px;
}
.disclosure-content {
  opacity: 0;
  transform: translateY(-6px);
  transition:
    opacity var(--dur-fast) var(--ease-out),
    transform var(--dur) var(--ease-out);
}
.disclosure[data-open] .disclosure-content {
  opacity: 1;
  transform: none;
  /* Fade in once the space has started to open */
  transition-delay: 30ms;
}
</style>
