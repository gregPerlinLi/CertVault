<script setup lang="ts">
/* Services */
const route = useRoute();
const { t } = useI18n();

/* Reactives */
const drawer = ref(false);
watch(
  () => route.path,
  () => (drawer.value = false)
);
</script>

<template>
  <div class="flex gap-4 min-h-dvh p-3 sm:p-4">
    <!-- Nav island (desktop) -->
    <aside
      class="glass hidden lg:flex flex-col h-[calc(100dvh-2rem)] p-4 shrink-0 sticky top-4 w-64">
      <RouterLink
        class="flex items-center mb-6 px-2 pt-1"
        to="/dashboard"
        :aria-label="t('nav.home')">
        <img
          class="h-9"
          alt="CertVault"
          draggable="false"
          src="@/assets/logo.svg" />
      </RouterLink>
      <AppSidebar class="grow" />
    </aside>

    <!-- Nav drawer (mobile) -->
    <Drawer
      v-model:visible="drawer"
      class="glass-drawer"
      :pt="{ content: { class: 'flex flex-col' } }">
      <template #header>
        <img
          class="h-8"
          alt="CertVault"
          draggable="false"
          src="@/assets/logo.svg" />
      </template>
      <AppSidebar class="grow" @navigate="drawer = false" />
    </Drawer>

    <!-- Work column -->
    <div class="flex flex-col gap-4 grow min-w-0">
      <AppHeader
        class="glass sticky top-3 z-40 sm:top-4"
        @open-menu="drawer = true" />
      <main class="min-w-0">
        <RouterView v-slot="{ Component, route: r }">
          <Transition name="page" mode="out-in">
            <!-- Single element root: <Transition> can't animate multi-root pages and leaves the outlet blank -->
            <div :key="r.path">
              <component :is="Component" />
            </div>
          </Transition>
        </RouterView>
      </main>
    </div>
  </div>
</template>

<style>
.p-drawer.glass-drawer {
  margin: 0.75rem;
  height: calc(100dvh - 1.5rem);
  width: min(18rem, calc(100vw - 1.5rem));
  border-radius: var(--island-radius);
  background: var(--glass-bg-strong);
  border: 1px solid var(--glass-border);
  -webkit-backdrop-filter: blur(24px) saturate(170%);
  backdrop-filter: blur(24px) saturate(170%);
  box-shadow:
    inset 0 1px 0 var(--glass-highlight),
    0 30px 60px -24px var(--glass-shadow);
}
</style>
