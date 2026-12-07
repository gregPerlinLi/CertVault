<script setup lang="ts">
// SelectButton with a thumb that slides to the selected option
defineOptions({ inheritAttrs: false });

/* Models */
const model = defineModel<any>();

/* Reactive */
const root = useTemplateRef<HTMLElement>("root");
const thumb = reactive({ x: 0, y: 0, w: 0, h: 0, ready: false, shown: false });

/* Actions */
const sync = () => {
  const el = root.value;
  const target = el?.querySelector<HTMLElement>(
    ".p-togglebutton-checked .p-togglebutton-content"
  );
  if (!el || !target) {
    thumb.shown = false;
    return;
  }
  const base = el.getBoundingClientRect();
  const r = target.getBoundingClientRect();
  thumb.x = r.left - base.left;
  thumb.y = r.top - base.top;
  thumb.w = r.width;
  thumb.h = r.height;
  thumb.shown = true;
  // Skip the transition on first placement
  if (!thumb.ready) {
    requestAnimationFrame(() => (thumb.ready = true));
  }
};

/* Watches */
watch(model, () => nextTick(sync), { flush: "post" });
onMounted(() => nextTick(sync));
useResizeObserver(root, sync);
</script>

<template>
  <div ref="root" class="slide-select" v-bind="{ class: $attrs.class }">
    <span
      class="slide-thumb"
      aria-hidden="true"
      :data-ready="thumb.ready || undefined"
      :style="{
        transform: `translate(${thumb.x}px, ${thumb.y}px)`,
        width: `${thumb.w}px`,
        height: `${thumb.h}px`,
        opacity: thumb.shown ? 1 : 0
      }"></span>
    <SelectButton v-model="model" v-bind="{ ...$attrs, class: undefined }">
      <template v-for="(_, name) in $slots" #[name]="slotProps">
        <slot :name="name" v-bind="slotProps ?? {}"></slot>
      </template>
    </SelectButton>
  </div>
</template>

<style scoped>
.slide-select {
  position: relative;
  display: inline-flex;
  isolation: isolate;
}
.slide-thumb {
  position: absolute;
  top: 0;
  left: 0;
  z-index: 1;
  pointer-events: none;
  border-radius: var(--p-togglebutton-content-border-radius);
  background: var(--p-togglebutton-content-checked-background);
  box-shadow: var(--p-togglebutton-content-checked-shadow);
}
.slide-thumb[data-ready] {
  transition:
    transform 380ms var(--ease-spring),
    width 380ms var(--ease-spring),
    height 380ms var(--ease-spring),
    opacity var(--dur-fast) ease;
}
/* The thumb replaces the per-option checked background */
.slide-select :deep(.p-togglebutton-content) {
  position: relative;
  z-index: 2;
  background: transparent !important;
  box-shadow: none !important;
}
.slide-select :deep(.p-togglebutton-label) {
  transition: color var(--dur) var(--ease-out);
}
</style>
