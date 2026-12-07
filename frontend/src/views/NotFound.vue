<script setup lang="ts">
const { t } = useI18n();
</script>

<template>
  <main class="flex items-center justify-center min-h-dvh p-4">
    <div class="glass flex flex-col gap-4 items-start max-w-md p-8 rise w-full">
      <p class="font-semibold num text-accent text-sm tracking-[0.12em]">
        {{ t("notFound.code") }}
      </p>
      <h1 class="font-semibold text-2xl text-balance text-ink tracking-tight">
        {{ t("notFound.title") }}
      </h1>
      <p class="text-ink-muted">{{ t("notFound.body") }}</p>
      <Button
        as="router-link"
        class="mt-2"
        icon="pi pi-arrow-left"
        to="/"
        :label="t('notFound.home')" />
    </div>
  </main>
</template>
