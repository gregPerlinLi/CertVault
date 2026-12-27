<script setup lang="ts">
// Logo and name of this installation; the CertVault wordmark as long as neither was changed
const { name, isCustom } = useBranding();
</script>

<template>
  <img
    v-if="!isCustom"
    class="h-9 max-w-none"
    draggable="false"
    src="@/assets/logo.svg"
    :alt="name" />
  <span v-else class="flex gap-2.5 h-9 items-center">
    <!-- As wide as the collapsed sidebar shows -->
    <AppMark class="h-[1.875rem] shrink-0 w-[1.875rem]" />
    <span
      class="font-semibold leading-tight line-clamp-2 max-w-[8.75rem] text-ink tracking-tight"
      :class="name.length > 8 ? 'text-sm' : 'text-lg'"
      :title="name"
      >{{ name }}</span
    >
  </span>
</template>
