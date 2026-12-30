<script setup lang="ts">
import type { MessageKey } from "@/composables/i18n";
import type { ThemeMode } from "@/composables/theme";

// Emits
defineEmits<{ openMenu: [] }>();

/* Services */
const route = useRoute();
const router = useRouter();
const { t, locale } = useI18n();
const { preference, setPreference } = useTheme();
const { pinned, toggle: toggleSidebar } = useSidebar();
const { visible: aboutOpen } = useAbout();
const { visible: paletteOpen, shortcut } = useCommandPalette();
const { busy, trySignOut } = useSignOut();
const isPhone = useMediaQuery("(max-width: 639px)");

/* Stores */
const { displayName, username, displayRole, getRoleClass } = useUserStore();

/* Reactives */
const userMenu = useTemplateRef("user-menu");

/* Computed */
const title = computed(() =>
  t((route.meta.title as MessageKey | undefined) ?? "nav.dashboard")
);
const initials = computed(() =>
  (displayName.value ?? username.value ?? "?").trim().slice(0, 1).toUpperCase()
);
const sidebarLabel = computed(() => t(pinned.value ? "nav.float" : "nav.pin"));
const themeOrder: ThemeMode[] = ["auto", "light", "dark"];
const themeIcon = computed(
  () =>
    ({
      auto: "pi-desktop",
      light: "pi-sun",
      dark: "pi-moon"
    })[preference.value]
);
const themeLabel = computed(() =>
  t(
    (
      {
        auto: "header.themeAuto",
        light: "header.themeLight",
        dark: "header.themeDark"
      } as const
    )[preference.value]
  )
);
const menuItems = computed(() => [
  {
    label: t("nav.profile"),
    icon: "pi pi-user",
    command: () => router.push("/dashboard/account/profile")
  },
  {
    label: t("nav.security"),
    icon: "pi pi-shield",
    command: () => router.push("/dashboard/account/security")
  },
  {
    label: t("nav.integrations"),
    icon: "pi pi-key",
    command: () => router.push("/dashboard/account/integrations")
  },
  { separator: true },
  // On phones the buttons for these have no room in the header
  ...(isPhone.value
    ? [
        {
          label: themeLabel.value,
          icon: `pi ${themeIcon.value}`,
          command: () => cycleTheme()
        },
        {
          label: t("header.switchLang"),
          icon: "pi pi-language",
          command: () => toggleLocale()
        },
        { separator: true }
      ]
    : []),
  {
    label: t("about.title"),
    icon: "pi pi-info-circle",
    command: () => (aboutOpen.value = true)
  },
  {
    label: t("auth.signOut"),
    icon: "pi pi-sign-out",
    class: "menu-danger",
    command: () => trySignOut()
  }
]);

/* Actions */
const cycleTheme = (ev?: MouseEvent) => {
  const idx = themeOrder.indexOf(preference.value);
  setPreference(themeOrder[(idx + 1) % themeOrder.length], ev?.currentTarget);
};
const toggleLocale = () => {
  locale.value = locale.value === "zh-CN" ? "en" : "zh-CN";
};
const menuOpen = ref(false);
</script>

<template>
  <header class="flex gap-3 items-center px-3 py-2.5 sm:px-4">
    <Button
      class="lg:hidden"
      icon="pi pi-bars"
      severity="secondary"
      variant="text"
      rounded
      :aria-label="t('nav.openMenu')"
      @click="$emit('openMenu')"></Button>
    <Button
      v-tooltip.bottom="sidebarLabel"
      class="-ml-1.5 hidden lg:inline-flex shrink-0"
      severity="secondary"
      variant="text"
      rounded
      :aria-label="sidebarLabel"
      @click="toggleSidebar">
      <svg
        class="h-5 w-5"
        aria-hidden="true"
        fill="none"
        stroke="currentColor"
        stroke-linejoin="round"
        stroke-width="1.6"
        viewBox="0 0 24 24">
        <rect height="16" rx="3" width="18" x="3" y="4" />
        <path d="M9 4v16" />
        <rect
          class="side-fill"
          fill="currentColor"
          height="16"
          stroke="none"
          width="6"
          x="3"
          y="4"
          :data-on="pinned || undefined" />
      </svg>
    </Button>

    <Transition name="fade" mode="out-in">
      <h1
        :key="title"
        class="font-semibold min-w-0 text-ink text-lg tracking-tight truncate sm:text-xl">
        {{ title }}
      </h1>
    </Transition>

    <div class="flex gap-1 items-center ml-auto">
      <!-- Command palette: looks like a search field where there is room for one -->
      <button
        class="hidden md:flex mr-1 palette-trigger"
        type="button"
        aria-haspopup="dialog"
        aria-keyshortcuts="Control+K Meta+K"
        :aria-expanded="paletteOpen"
        @click="paletteOpen = true">
        <i class="pi pi-search text-xs" aria-hidden="true"></i>
        <span class="grow text-left truncate">{{ t("palette.open") }}</span>
        <kbd aria-hidden="true">{{ shortcut }}</kbd>
      </button>
      <Button
        class="md:hidden"
        icon="pi pi-search"
        severity="secondary"
        variant="text"
        rounded
        aria-haspopup="dialog"
        :aria-expanded="paletteOpen"
        :aria-label="t('palette.open')"
        @click="paletteOpen = true"></Button>
      <MessageBell />
      <ToggleIconButton
        v-tooltip.bottom="themeLabel"
        class="max-sm:hidden"
        :aria-label="themeLabel"
        :icon="themeIcon"
        @click="cycleTheme" />
      <ToggleIconButton
        v-tooltip.bottom="t('header.switchLang')"
        class="max-sm:hidden w-10"
        :aria-label="t('header.switchLang')"
        :text="t('header.langShort')"
        @click="toggleLocale" />

      <button
        class="user-chip"
        type="button"
        aria-haspopup="menu"
        :aria-expanded="menuOpen"
        :aria-label="t('header.userMenu')"
        :disabled="busy"
        @click="userMenu?.toggle($event)">
        <span class="avatar" aria-hidden="true">{{ initials }}</span>
        <span class="hidden flex-col items-start leading-tight min-w-0 sm:flex">
          <span
            class="font-semibold max-w-40 text-sm truncate"
            :class="getRoleClass() ?? 'text-ink'">
            {{ displayName }}
          </span>
          <span class="text-ink-faint text-xs">{{ displayRole }}</span>
        </span>
        <i
          class="chip-chevron hidden pi pi-chevron-down text-[0.65rem] text-ink-faint sm:block"
          :data-open="menuOpen || undefined"
          aria-hidden="true"></i>
      </button>
      <Menu
        ref="user-menu"
        :model="menuItems"
        popup
        @hide="menuOpen = false"
        @show="menuOpen = true" />
    </div>
  </header>
</template>

<style scoped>
.side-fill {
  opacity: 0;
  transition: opacity var(--dur) var(--ease-out);
}
.side-fill[data-on] {
  opacity: 0.35;
}
.palette-trigger {
  gap: 0.625rem;
  align-items: center;
  width: 13rem;
  height: 2.25rem;
  padding: 0 0.5rem 0 0.875rem;
  border-radius: 999px;
  background: var(--well);
  border: 1px solid var(--hairline);
  color: var(--ink-faint);
  font-size: 0.8125rem;
  cursor: pointer;
  transition:
    color var(--dur-fast) ease,
    background-color var(--dur-fast) ease;
}
@media (width >= 80rem) {
  .palette-trigger {
    width: 18rem;
  }
}
.palette-trigger:hover {
  color: var(--ink);
  background: var(--accent-soft);
}
.palette-trigger kbd {
  flex-shrink: 0;
  padding: 0.05rem 0.4rem;
  border: 1px solid var(--hairline);
  border-radius: 999px;
  font-size: 0.6875rem;
}
.chip-chevron {
  transition: transform var(--dur) var(--ease-out);
}
.chip-chevron[data-open] {
  transform: rotate(180deg);
}
.user-chip {
  display: flex;
  align-items: center;
  gap: 0.625rem;
  margin-left: 0.25rem;
  padding: 0.25rem 0.75rem 0.25rem 0.25rem;
  border-radius: 999px;
  background: var(--well);
  border: 1px solid var(--hairline);
  transition:
    background-color var(--dur-fast) ease,
    transform var(--dur-fast) var(--ease-out);
}
.user-chip:hover {
  background: var(--accent-soft);
}
.user-chip:active {
  transform: scale(0.97);
}
.avatar {
  display: grid;
  place-items: center;
  width: 2rem;
  height: 2rem;
  border-radius: 999px;
  font-size: 0.8125rem;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(160deg, #6b9ff7, #1a62d1);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.35);
}
:global(.menu-danger .p-menu-item-label),
:global(.menu-danger .p-menu-item-icon) {
  color: var(--danger) !important;
}
</style>
