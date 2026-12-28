<script setup lang="ts">
const { flat = false, padded = true } = defineProps<{
  title?: string;
  description?: string;
  flat?: boolean;
  padded?: boolean;
}>();
</script>

<template>
  <section
    class="flex flex-col min-w-0 overflow-hidden"
    :class="flat ? 'glass-flat' : 'glass'">
    <header
      v-if="title || $slots.actions || $slots.title"
      class="flex flex-wrap gap-3 items-center justify-between px-5 pt-4"
      :class="padded ? 'pb-0' : 'pb-3'">
      <div class="flex flex-col gap-0.5 min-w-0">
        <slot name="title">
          <h2 class="font-semibold text-base text-ink tracking-tight">
            {{ title }}
          </h2>
        </slot>
        <p
          v-if="description || $slots.description"
          class="text-ink-muted text-sm">
          <slot name="description">
            <Transition mode="out-in" name="fade">
              <span :key="description">{{ description }}</span>
            </Transition>
          </slot>
        </p>
      </div>
      <div v-if="$slots.actions" class="flex flex-wrap gap-2 items-center">
        <slot name="actions"></slot>
      </div>
    </header>
    <div v-auto-height class="min-w-0 overflow-hidden">
      <div :class="padded ? 'p-5' : ''" class="min-w-0">
        <slot></slot>
      </div>
    </div>
  </section>
</template>
