<script setup lang="ts">
// Frame of the pages outside the dashboard that answer an application: brand, card, language switch
const { t, locale } = useI18n();
</script>

<template>
  <main class="flex flex-col gap-5 items-center min-h-dvh p-4 sm:py-12">
    <div class="flex items-center justify-between max-w-lg rise w-full">
      <RouterLink class="flex gap-2.5 items-center" to="/dashboard">
        <img class="h-8 w-8" alt="" draggable="false" src="/favicon.svg" />
        <span class="font-semibold text-ink">CertVault</span>
      </RouterLink>
      <ToggleIconButton
        class="w-10"
        :aria-label="t('header.switchLang')"
        :text="t('header.langShort')"
        @click="locale = locale === 'zh-CN' ? 'en' : 'zh-CN'" />
    </div>
    <div class="glass max-w-lg p-6 rise sm:p-8 w-full" style="--i: 1">
      <slot></slot>
    </div>
  </main>
</template>
