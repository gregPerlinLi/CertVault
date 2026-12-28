<script setup lang="ts">
import type { MessageKey } from "@/composables/i18n";
import { countCrossRequests } from "@api/admin/cert/cross";

// Properties
/** Only the icons fit; the texts are faded out but keep their place, so nothing jumps */
defineProps<{ compact?: boolean }>();

// Emits
const emit = defineEmits<{ navigate: [] }>();

/* Services */
const route = useRoute();
const { t } = useI18n();
const { visible: aboutOpen } = useAbout();

/* Stores */
const { displayRole, isAdmin, isSuperadmin } = useUserStore();

/* Types */
interface NavItem {
  to: string;
  label: MessageKey;
  icon: string;
  /** Things waiting for the user */
  badge?: number;
}
interface NavGroup {
  label: MessageKey;
  items: NavItem[];
}

/* Cross-signing requests waiting for this user, checked again on every page */
const waiting = ref(0);
watch(
  () => route.path,
  async () => {
    if (isAdmin.value || isSuperadmin.value) {
      waiting.value = await countCrossRequests().catch(() => waiting.value);
    }
  },
  { immediate: true }
);

/* Private keys the CLI asked for; new ones also show up while staying on a page */
const { waiting: cliWaiting, refresh: refreshCli } = useCliRequests();
watch(() => route.path, refreshCli, { immediate: true });
useIntervalFn(() => {
  if (!document.hidden) {
    void refreshCli();
  }
}, 30_000);

/* Actions */
const openAbout = () => {
  emit("navigate");
  aboutOpen.value = true;
};

/* Computed */
const groups = computed<NavGroup[]>(() => {
  const ret: NavGroup[] = [
    {
      label: "nav.overview",
      items: [{ to: "/dashboard", label: "nav.dashboard", icon: "pi-gauge" }]
    },
    {
      label: "nav.certificates",
      items: [
        {
          to: "/dashboard/certificates/ca",
          label: "nav.caCerts",
          icon: "pi-building-columns"
        },
        {
          to: "/dashboard/certificates/ssl",
          label: "nav.sslCerts",
          icon: "pi-verified"
        },
        { to: "/dashboard/tools", label: "nav.tools", icon: "pi-wrench" },
        {
          to: "/dashboard/cli-requests",
          label: "nav.cliRequests",
          icon: "pi-code",
          badge: cliWaiting.value
        }
      ]
    }
  ];
  if (isAdmin.value || isSuperadmin.value) {
    ret.push({
      label: "nav.administration",
      items: [
        { to: "/dashboard/users", label: "nav.users", icon: "pi-users" },
        { to: "/dashboard/binding", label: "nav.binding", icon: "pi-link" },
        {
          to: "/dashboard/cross-signing",
          label: "nav.cross",
          icon: "pi-arrow-right-arrow-left",
          badge: waiting.value
        },
        ...(isSuperadmin.value
          ? [
              {
                to: "/dashboard/sessions",
                label: "nav.sessions" as MessageKey,
                icon: "pi-desktop"
              },
              {
                to: "/dashboard/audit",
                label: "nav.audit" as MessageKey,
                icon: "pi-history"
              },
              {
                to: "/dashboard/settings",
                label: "nav.settings" as MessageKey,
                icon: "pi-sliders-h"
              }
            ]
          : [])
      ]
    });
  }
  ret.push({
    label: "nav.account",
    items: [
      {
        to: "/dashboard/account/profile",
        label: "nav.profile",
        icon: "pi-user"
      },
      {
        to: "/dashboard/account/security",
        label: "nav.security",
        icon: "pi-shield"
      },
      {
        to: "/dashboard/account/integrations",
        label: "nav.integrations",
        icon: "pi-key"
      }
    ]
  });
  return ret;
});

/* Liquid pill: follows the active link with a transform */
const listEl = useTemplateRef<HTMLElement>("list");
const pill = reactive({ y: 0, h: 0, visible: false });
const syncPill = () => {
  const el = listEl.value?.querySelector<HTMLElement>("[data-active='true']");
  if (!el) {
    pill.visible = false;
    return;
  }
  pill.y = el.offsetTop;
  pill.h = el.offsetHeight;
  pill.visible = true;
};
watch(
  () => [route.path, groups.value.length],
  () => nextTick(syncPill)
);
onMounted(() => nextTick(syncPill));
useResizeObserver(listEl, syncPill);
</script>

<template>
  <nav
    class="flex flex-col h-full"
    :aria-label="t('nav.label')"
    :data-compact="compact || undefined">
    <div ref="list" class="relative flex flex-col gap-5">
      <!-- Sliding pill -->
      <span
        class="nav-pill"
        aria-hidden="true"
        :style="{
          transform: `translateY(${pill.y}px)`,
          height: `${pill.h}px`,
          opacity: pill.visible ? 1 : 0
        }"></span>

      <div v-for="group in groups" :key="group.label" class="flex flex-col">
        <p
          class="font-semibold mb-1.5 nav-text px-3 text-[0.6875rem] text-ink-faint tracking-[0.08em] uppercase">
          {{ t(group.label) }}
        </p>
        <RouterLink
          v-for="item in group.items"
          :key="item.to"
          class="nav-link"
          :data-active="route.path === item.to"
          :to="item.to"
          @click="emit('navigate')">
          <i class="pi shrink-0 text-[0.95rem]" :class="item.icon"></i>
          <span class="nav-text">{{ t(item.label) }}</span>
          <Transition name="fade">
            <span v-if="item.badge" class="ml-auto nav-badge num">
              {{ item.badge }}
              <span class="sr-only">{{ t("nav.waiting") }}</span>
            </span>
          </Transition>
        </RouterLink>
      </div>
    </div>

    <div
      class="border-hairline border-t flex flex-col gap-1 mt-auto nav-text pt-4 px-3">
      <p class="text-ink-faint text-xs">
        {{ t("nav.viewAs", { role: displayRole ?? "" }) }}
      </p>
      <div class="flex gap-4 items-center">
        <a
          class="hover:text-accent inline-flex items-center gap-1.5 text-ink-muted text-xs"
          href="/swagger-ui/index.html"
          rel="noopener noreferrer"
          target="_blank">
          {{ t("nav.apiDocs") }}
          <i class="pi pi-arrow-up-right text-[0.6rem]"></i>
        </a>
        <button
          class="cursor-pointer hover:text-accent text-ink-muted text-xs"
          type="button"
          aria-haspopup="dialog"
          @click="openAbout">
          {{ t("about.title") }}
        </button>
      </div>
    </div>
  </nav>
</template>

<style scoped>
.nav-text {
  white-space: nowrap;
  transition: opacity var(--dur-fast) var(--ease-out);
}
[data-compact] .nav-text {
  opacity: 0;
}
/* In the rail the count moves onto the icon */
[data-compact] .nav-badge {
  position: absolute;
  top: 0;
  left: 1.375rem;
  min-width: 1rem;
  padding: 0 0.25rem;
  font-size: 0.625rem;
  line-height: 1rem;
  color: var(--accent-ink);
  background: var(--accent);
}
.nav-badge {
  min-width: 1.25rem;
  padding: 0 0.375rem;
  border-radius: 999px;
  font-size: 0.6875rem;
  line-height: 1.25rem;
  text-align: center;
  color: var(--accent);
  background: var(--accent-soft);
}
.nav-link {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.55rem 0.75rem;
  border-radius: 14px;
  font-size: 0.875rem;
  font-weight: 500;
  color: var(--ink-muted);
  transition: color var(--dur-fast) ease;
}
.nav-link:hover {
  color: var(--ink);
}
.nav-link[data-active="true"] {
  color: var(--accent);
  font-weight: 600;
}
.app-dark .nav-link[data-active="true"] {
  color: var(--ink);
}

.nav-pill {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  z-index: 0;
  border-radius: 14px;
  background:
    linear-gradient(
      180deg,
      color-mix(in srgb, var(--accent), transparent 78%),
      color-mix(in srgb, var(--accent), transparent 88%)
    ),
    var(--glass-tint);
  box-shadow:
    inset 0 1px 0 var(--glass-highlight),
    inset 0 0 0 1px color-mix(in srgb, var(--accent), transparent 75%),
    0 6px 16px -8px color-mix(in srgb, var(--accent), transparent 40%);
  /* Only the position animates; every nav link has the same height */
  transition:
    transform 420ms var(--ease-spring),
    opacity var(--dur) ease;
  will-change: transform;
}
</style>
