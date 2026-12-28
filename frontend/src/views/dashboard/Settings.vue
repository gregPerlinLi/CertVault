<script setup lang="ts">
// System settings that take precedence over environment variables. Edits are collected and saved together.
import type { SystemSettingDTO } from "@api/types";
import { getSystemSettings } from "@api/superadmin/settings";
import { settingProblem } from "@utils/settings";
import { useConfirm } from "primevue/useconfirm";

const GROUPS = [
  "branding",
  "session",
  "passkey",
  "ai",
  "pki",
  "audit"
] as const;

/* Services */
const confirm = useConfirm();
const { t } = useI18n();
const { error } = useNotify();
const { loadInfo } = usePasskeys();
const { load: loadBranding } = useBranding();
const { isActive, getSignal } = useAsyncGuard();

/* Reactive */
const settings = ref<SystemSettingDTO[]>([]);
const loading = ref(true);
const saving = ref(false);
/** Edited values by key; null goes back to the environment */
const drafts = ref<Record<string, string | null>>({});

/* Computed */
const isDirty = (s: SystemSettingDTO) => {
  const d = drafts.value[s.key];
  return d === undefined ? false : d === null ? s.overridden : d !== s.value;
};
const changes = computed(() =>
  settings.value
    .filter(isDirty)
    .map((setting) => ({ setting, value: drafts.value[setting.key] ?? null }))
);
const invalid = computed(() =>
  changes.value.some(
    ({ setting, value }) =>
      !!settingProblem(setting, value ?? setting.defaultValue, t)
  )
);

/* Actions */
const draftOf = (s: SystemSettingDTO) => {
  const d = drafts.value[s.key];
  return d === undefined ? s.value : d;
};
const load = async () => {
  loading.value = true;
  try {
    const list = await getSystemSettings({ abort: { signal: getSignal() } });
    settings.value = list ?? [];
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("settings.loadFailed"));
    }
  }
  loading.value = false;
};
const onSaved = async () => {
  await Promise.all([load(), loadInfo(true), loadBranding()]);
  drafts.value = {};
};

/* Hooks */
onMounted(load);
onBeforeRouteLeave(
  () =>
    changes.value.length === 0 ||
    new Promise<boolean>((resolve) =>
      confirm.require({
        header: t("settings.leaveTitle"),
        message: t("settings.leaveMessage", { n: changes.value.length }),
        icon: "pi pi-exclamation-triangle",
        modal: true,
        acceptProps: { severity: "danger", label: t("settings.discard") },
        rejectProps: { severity: "secondary", label: t("settings.stay") },
        accept: () => resolve(true),
        reject: () => resolve(false),
        onHide: () => resolve(false)
      })
    )
);
</script>

<template>
  <div class="flex flex-col gap-4">
    <p class="px-1 rise text-ink-muted text-sm">{{ t("settings.intro") }}</p>

    <div v-if="loading && settings.length === 0" class="flex flex-col gap-4">
      <Skeleton v-for="i in 3" :key="i" border-radius="24px" height="14rem" />
    </div>
    <div v-else-if="settings.length === 0">
      <Button
        icon="pi pi-refresh"
        severity="secondary"
        variant="outlined"
        :label="t('common.retry')"
        @click="load"></Button>
    </div>
    <template v-else>
      <Island
        class="rise"
        :description="t('oidc.desc')"
        :title="t('oidc.title')">
        <OidcProviderList />
      </Island>
      <Island
        v-for="(group, i) in GROUPS"
        :key="group"
        class="rise"
        :description="t(`settings.groups.${group}.desc`)"
        :padded="false"
        :style="{ '--i': i + 1 }"
        :title="t(`settings.groups.${group}.title`)">
        <SettingRow
          v-for="s in settings.filter((x) => x.group === group)"
          :key="s.key"
          :dirty="isDirty(s)"
          :disabled="saving"
          :model-value="draftOf(s)"
          :setting="s"
          @update:model-value="(v) => (drafts[s.key] = v)" />
      </Island>
      <p class="leading-relaxed px-1 text-ink-faint text-xs">
        {{ t("settings.envOnly") }}
      </p>
    </template>

    <Transition name="bar">
      <div v-if="changes.length > 0" class="glass save-bar" role="status">
        <span class="font-medium mr-auto text-ink text-sm">
          <Transition mode="out-in" name="swap">
            <span :key="changes.length">{{
              t("settings.pending", { n: changes.length })
            }}</span>
          </Transition>
        </span>
        <Button
          severity="secondary"
          size="small"
          variant="text"
          :label="t('settings.discard')"
          @click="drafts = {}"></Button>
        <Button
          size="small"
          :disabled="invalid"
          :label="t('settings.reviewSave')"
          @click="saving = true"></Button>
      </div>
    </Transition>

    <SaveSettingsDlg
      v-model:visible="saving"
      :changes="changes"
      @saved="onSaved" />
  </div>
</template>

<style scoped>
.save-bar {
  position: sticky;
  bottom: max(1rem, env(safe-area-inset-bottom));
  z-index: 30;
  display: flex;
  gap: 0.5rem;
  align-items: center;
  padding: 0.75rem 1rem 0.75rem 1.25rem;
  background: var(--glass-bg-strong);
}
.bar-enter-active,
.bar-leave-active {
  transition:
    opacity var(--dur) var(--ease-out),
    transform var(--dur) var(--ease-out);
}
.bar-enter-from,
.bar-leave-to {
  opacity: 0;
  transform: translateY(12px);
}
</style>
