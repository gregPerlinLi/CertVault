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

/* Floating sidebar: opens for a mouse resting on it and for keyboard focus. A tap on the rail just navigates. */
const { pinned, toggle } = useSidebar();
const open = ref(false);
const compact = computed(() => !pinned.value && !open.value);
let timer: ReturnType<typeof setTimeout> | undefined;
const setOpen = (value: boolean, delay = 0) => {
  clearTimeout(timer);
  timer = setTimeout(() => (open.value = value), delay);
};
const onEnter = (ev: PointerEvent) => {
  if (ev.pointerType === "mouse") {
    setOpen(true, 100);
  }
};
const onLeave = (ev: PointerEvent) => {
  const panel = ev.currentTarget as HTMLElement;
  if (!panel.querySelector(":focus-visible")) {
    setOpen(false, 200);
  }
};
const onFocusIn = (ev: FocusEvent) => {
  if ((ev.target as HTMLElement).matches(":focus-visible")) {
    setOpen(true);
  }
};
const onFocusOut = (ev: FocusEvent) => {
  const panel = ev.currentTarget as HTMLElement;
  if (
    !panel.contains(ev.relatedTarget as Node | null) &&
    !panel.matches(":hover")
  ) {
    setOpen(false);
  }
};
watch(pinned, () => setOpen(false));
onBeforeUnmount(() => clearTimeout(timer));
</script>

<template>
  <div class="flex gap-4 min-h-dvh p-3 safe-pad sm:p-4">
    <!-- Nav island (desktop) -->
    <aside
      class="h-[calc(100dvh-2rem)] hidden lg:block nav-slot shrink-0 sticky top-4 z-50"
      :data-pinned="pinned || undefined">
      <div
        class="flex flex-col glass nav-panel p-4 rise"
        :data-compact="compact || undefined"
        :data-over="(!pinned && open) || undefined"
        @focusin="onFocusIn"
        @focusout="onFocusOut"
        @keydown.esc="setOpen(false)"
        @pointerenter="onEnter"
        @pointerleave="onLeave">
        <RouterLink
          class="mb-6 mx-2 nav-logo pt-1"
          to="/dashboard"
          :aria-label="t('nav.home')">
          <img
            class="h-9 max-w-none"
            alt="CertVault"
            draggable="false"
            src="@/assets/logo.svg" />
        </RouterLink>
        <!-- The open panel covers the toggle in the header -->
        <Transition name="fade">
          <Button
            v-if="!pinned && open"
            class="absolute! right-3 top-4"
            icon="pi pi-thumbtack"
            severity="secondary"
            variant="text"
            rounded
            :aria-label="t('nav.pin')"
            :title="t('nav.pin')"
            @click="toggle"></Button>
        </Transition>
        <AppSidebar class="grow nav-scroll" :compact="compact" />
      </div>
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
        class="glass rise safe-top sticky top-3 z-40 sm:top-4"
        style="--i: 1"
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
.safe-pad {
  padding-top: max(0.75rem, env(safe-area-inset-top));
  padding-left: max(0.75rem, env(safe-area-inset-left));
  padding-right: max(0.75rem, env(safe-area-inset-right));
  padding-bottom: max(0.75rem, env(safe-area-inset-bottom));
}
@media (width >= 40rem) {
  .safe-pad {
    padding-top: max(1rem, env(safe-area-inset-top));
    padding-left: max(1rem, env(safe-area-inset-left));
    padding-right: max(1rem, env(safe-area-inset-right));
    padding-bottom: max(1rem, env(safe-area-inset-bottom));
  }
}
.safe-top {
  top: max(0.75rem, env(safe-area-inset-top));
}
@media (width >= 40rem) {
  .safe-top {
    top: max(1rem, env(safe-area-inset-top));
  }
}
/* The slot takes the space, the panel may be wider than it and then lies over the page */
.nav-slot {
  width: 4.5rem;
  transition: width var(--dur) var(--ease-out);
}
.nav-slot[data-pinned],
.nav-panel {
  width: 16rem;
}
.nav-panel {
  position: absolute;
  inset-block: 0;
  left: 0;
  overflow: hidden;
  transition:
    width var(--dur) var(--ease-out),
    background-color var(--dur) var(--ease-out),
    box-shadow var(--dur) var(--ease-out);
}
.nav-panel[data-compact] {
  width: 4.5rem;
}
.nav-panel[data-over] {
  /* Page text must not show through the links */
  background-color: color-mix(in srgb, var(--sky-base) 96%, transparent);
  box-shadow:
    inset 0 1px 0 var(--glass-highlight),
    0 30px 60px -24px var(--glass-shadow);
}
/* Only the shield is left in the rail */
.nav-logo {
  flex-shrink: 0;
  width: 13rem;
  overflow: hidden;
  transition: width var(--dur) var(--ease-out);
}
.nav-panel[data-compact] .nav-logo {
  width: 1.875rem;
}
/* Low windows: the links scroll inside the island. The margin leaves room for focus rings */
.nav-scroll {
  min-height: 0;
  margin-inline: -4px;
  padding-inline: 4px;
  overflow: hidden auto;
  scrollbar-width: thin;
}
.nav-panel[data-compact] .nav-scroll {
  scrollbar-width: none;
}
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
