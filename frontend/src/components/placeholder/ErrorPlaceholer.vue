<script setup lang="ts">
const { t } = useI18n();
</script>

<template>
  <div
    class="flex flex-col gap-2 h-48 items-center justify-center reveal text-danger">
    <i class="pi pi-times-circle text-3xl"></i>
    <p class="text-sm">{{ t("common.loadComponentFailed") }}</p>
  </div>
</template>
