<script setup lang="ts">
// What this installation runs, and where to find help. Always names CertVault, whatever the installation is called
import type { MessageKey } from "@/composables/i18n";
import { getAbout } from "@api/user/about";

const REPO = "https://github.com/gregPerlinLi/CertVault";

/* Services */
const { visible } = useAbout();
const { t, locale } = useI18n();
const { name, isCustom } = useBranding();

/* Reactive */
const version = ref<string | null>(null);
const failed = ref(false);

/* Computed */
const links = computed<{ key: MessageKey; icon: string; href: string }[]>(
  () => [
    {
      key: "about.docs",
      icon: "pi-book",
      href: `${REPO}/wiki${locale.value === "zh-CN" ? "/Home-CN" : ""}`
    },
    {
      key: "nav.apiDocs",
      icon: "pi-code",
      href: "/swagger-ui/index.html"
    },
    { key: "about.source", icon: "pi-github", href: REPO },
    {
      key: "about.issues",
      icon: "pi-comment",
      href: `${REPO}/issues`
    }
  ]
);

/* Watches */
watch(visible, async (open) => {
  if (!open || version.value) {
    return;
  }
  failed.value = false;
  try {
    version.value = (await getAbout()).version;
  } catch {
    failed.value = true;
  }
});
</script>

<template>
  <GlassDialog
    v-model:visible="visible"
    icon="pi-info-circle"
    width="28rem"
    :title="t('about.title')">
    <!-- The body clips its overflow: room for the glow of the logo -->
    <div class="flex flex-col gap-5 pt-2">
      <div class="flex gap-4 items-center">
        <AppMarkDraw class="h-14 shrink-0 w-14" />
        <div class="flex flex-col gap-0.5 min-w-0">
          <p class="break-words font-semibold text-ink text-xl tracking-tight">
            {{ name }}
          </p>
          <p class="text-ink-muted text-sm">
            {{ t(isCustom ? "about.poweredBy" : "about.tagline") }}
          </p>
        </div>
      </div>

      <dl class="divide-hairline divide-y px-4 rounded-[14px] well">
        <div class="flex gap-4 items-center justify-between py-2.5 text-sm">
          <dt class="text-ink-muted">{{ t("about.version") }}</dt>
          <dd class="font-code text-ink">
            <Transition mode="out-in" name="swap">
              <span v-if="version || failed" key="v">{{ version || "—" }}</span>
              <Skeleton v-else key="s" height="1.25rem" width="3.5rem" />
            </Transition>
          </dd>
        </div>
        <div class="flex gap-4 items-center justify-between py-2.5 text-sm">
          <dt class="text-ink-muted">{{ t("about.license") }}</dt>
          <dd>
            <a
              class="hover:underline text-accent"
              rel="noopener noreferrer"
              target="_blank"
              :href="`${REPO}/blob/main/LICENSE`"
              >Apache License 2.0</a
            >
          </dd>
        </div>
      </dl>

      <ul class="gap-2 grid sm:grid-cols-2">
        <li v-for="l in links" :key="l.key">
          <a
            class="about-link"
            rel="noopener noreferrer"
            target="_blank"
            :href="l.href">
            <i class="pi text-accent" :class="l.icon" aria-hidden="true"></i>
            {{ t(l.key) }}
            <i
              class="ml-auto pi pi-arrow-up-right text-[0.6rem] text-ink-faint"
              aria-hidden="true"></i>
          </a>
        </li>
      </ul>
    </div>
  </GlassDialog>
</template>

<style scoped>
.about-link {
  display: flex;
  gap: 0.625rem;
  align-items: center;
  padding: 0.625rem 0.75rem;
  border-radius: 14px;
  border: 1px solid var(--hairline);
  font-size: 0.875rem;
  color: var(--ink);
  transition: background-color var(--dur-fast) ease;
}
.about-link:hover {
  background: var(--accent-soft);
}
.about-link:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
</style>
