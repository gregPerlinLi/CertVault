<script setup lang="ts">
import type { ApiTokenDTO, ApiTokenScope } from "@/api/types";
import { createApiToken, getApiTokens, revokeApiToken } from "@/api/user/token";
import { useConfirm } from "primevue/useconfirm";

/* Async components */
const AsyncDataTable = useAsyncDataTable();

/* Services */
const confirm = useConfirm();
const { t, fmtDateTime } = useI18n();
const { success, info, warn, error, remove } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Stores */
const { isAdmin, isSuperadmin } = useUserStore();

/* Reactive */
const data = ref<ApiTokenDTO[]>([]);
const loading = ref(false);
const createVisible = ref(false);
const creating = ref(false);
const createdToken = ref<string | null>(null);
const nameInvalid = ref(false);
const form = reactive({
  name: "",
  scopes: ["read"] as ApiTokenScope[],
  expiresInDays: 90
});

/* Constants */
const expiryOptions = computed(() => [
  { label: t("tokens.exp7"), value: 7 },
  { label: t("tokens.exp30"), value: 30 },
  { label: t("tokens.exp90"), value: 90 },
  { label: t("tokens.exp365"), value: 365 },
  { label: t("tokens.exp0"), value: 0 }
]);
const scopeOptions = computed(() =>
  [
    {
      value: "read" as ApiTokenScope,
      description: t("tokens.scopeRead")
    },
    {
      value: "write" as ApiTokenScope,
      description: t("tokens.scopeWrite")
    },
    {
      value: "admin" as ApiTokenScope,
      description: t("tokens.scopeAdmin")
    }
  ].filter((s) => s.value !== "admin" || isAdmin.value || isSuperadmin.value)
);

/* Helpers */
const scopeTone = (s: ApiTokenScope) =>
  s === "admin" ? "danger" : s === "write" ? "warn" : "accent";
const status = (tk: ApiTokenDTO) => {
  if (tk.revoked) {
    return { label: t("tokens.revoked"), tone: "muted" as const };
  }
  if (tk.expiresAt !== null && new Date(tk.expiresAt) < new Date()) {
    return { label: t("tokens.expired"), tone: "warn" as const };
  }
  return { label: t("tokens.active"), tone: "success" as const };
};

/* Actions */
const refresh = async () => {
  loading.value = true;
  data.value = [];
  try {
    const page = await getApiTokens({
      page: 1,
      limit: 50,
      abort: { signal: getSignal() }
    });
    if (isActive.value) {
      data.value = page.list ?? [];
    }
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("tokens.fetchFailed"));
    }
  }
  loading.value = false;
};
const openCreate = () => {
  form.name = "";
  form.scopes = ["read"];
  form.expiresInDays = 90;
  nameInvalid.value = false;
  createdToken.value = null;
  createVisible.value = true;
};
const submitCreate = async () => {
  if (form.name.length === 0) {
    nameInvalid.value = true;
    warn(t("tokens.nameRequired"));
    return;
  }
  if (form.scopes.length === 0) {
    warn(t("tokens.scopeRequired"));
    return;
  }
  creating.value = true;
  try {
    const created = await createApiToken({
      name: form.name,
      scopes: form.scopes,
      expiresInDays: form.expiresInDays,
      abort: { timeout: 20000 }
    });
    createdToken.value = created.token;
    refresh();
  } catch (err: unknown) {
    error((err as Error).message, t("tokens.createFailed"));
  }
  creating.value = false;
};
const copyToken = async () => {
  if (createdToken.value === null) {
    return;
  }
  try {
    await navigator.clipboard.writeText(createdToken.value);
    success(t("common.copied"));
  } catch {
    warn(t("common.copyFailed"));
  }
};
const tryRevoke = (tk: ApiTokenDTO) =>
  confirm.require({
    header: t("tokens.revokeHeader"),
    message: t("tokens.revokeMessage", { name: tk.name }),
    icon: "pi pi-key",
    modal: true,
    acceptProps: { severity: "danger", label: t("tokens.revoke") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      const msg = info(t("tokens.revokeProgress"));
      try {
        await revokeApiToken({ uuid: tk.uuid });
        success(t("tokens.revokeDone"));
      } catch (err: unknown) {
        error((err as Error).message, t("tokens.revokeFailed"));
      }
      remove(msg);
      refresh();
    }
  });

/* Exposes */
defineExpose({ refresh });
</script>

<template>
  <AsyncDataTable
    data-key="uuid"
    :loading="loading"
    :row-class="(d: ApiTokenDTO) => (d.revoked ? 'row-muted' : '')"
    :row-hover="data.length > 0"
    :value="data"
    removable-sort
    scrollable>
    <template #header>
      <div class="flex gap-2 items-center justify-between">
        <Button
          v-tooltip.bottom="t('common.refresh')"
          icon="pi pi-refresh"
          severity="secondary"
          size="small"
          variant="text"
          rounded
          :aria-label="t('common.refresh')"
          :loading="loading"
          @click="refresh"></Button>
        <Button
          icon="pi pi-plus"
          size="small"
          :label="t('tokens.newToken')"
          @click="openCreate"></Button>
      </div>
    </template>
    <template #empty>
      <p class="py-8 text-center text-ink-muted text-sm">
        {{ t("tokens.empty") }}
      </p>
    </template>
    <Column field="name" :header="t('tokens.name')" sortable>
      <template #body="{ data }">
        <p class="font-medium max-w-56 text-ink truncate" :title="data.name">
          {{ data.name }}
        </p>
        <code class="font-code text-ink-faint text-xs whitespace-nowrap">
          {{ data.tokenPrefix }}…
        </code>
        <div class="flex flex-wrap gap-1 md:hidden mt-1.5">
          <StatusPill
            dot
            :label="status(data).label"
            :tone="status(data).tone" />
          <StatusPill
            v-for="s in data.scopes"
            :key="s"
            :label="s"
            :tone="scopeTone(s)" />
        </div>
        <p class="md:hidden mt-1 num text-ink-faint text-xs">
          {{ t("tokens.expires") }}:
          {{
            data.expiresAt === null
              ? t("common.never")
              : fmtDateTime(data.expiresAt)
          }}
        </p>
      </template>
    </Column>
    <Column
      :header="t('tokens.scopes')"
      :sort-field="(d: ApiTokenDTO) => d.scopes.join(',')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <div class="flex gap-1">
          <StatusPill
            v-for="s in data.scopes"
            :key="s"
            :label="s"
            :tone="scopeTone(s)" />
        </div>
      </template>
    </Column>
    <Column
      :header="t('tokens.status')"
      :sort-field="(d: ApiTokenDTO) => status(d).label"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <StatusPill dot :label="status(data).label" :tone="status(data).tone" />
      </template>
    </Column>
    <Column
      field="createdAt"
      :header="t('tokens.created')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <span class="num text-ink-muted text-sm whitespace-nowrap">
          {{ fmtDateTime(data.createdAt) }}
        </span>
      </template>
    </Column>
    <Column
      field="expiresAt"
      :header="t('tokens.expires')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <span class="num text-ink-muted text-sm whitespace-nowrap">
          {{
            data.expiresAt === null
              ? t("common.never")
              : fmtDateTime(data.expiresAt)
          }}
        </span>
      </template>
    </Column>
    <Column
      field="lastUsedAt"
      :header="t('tokens.lastUsed')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <span class="num text-ink-muted text-sm whitespace-nowrap">
          {{
            data.lastUsedAt === null
              ? t("common.never")
              : fmtDateTime(data.lastUsedAt)
          }}
        </span>
      </template>
    </Column>
    <Column :pt="{ bodyCell: { class: 'w-0' } }">
      <template #body="{ data }">
        <div class="flex justify-end">
          <OperationButton
            v-if="!data.revoked"
            icon="pi-trash"
            severity="danger"
            :label="t('tokens.revoke')"
            @click="tryRevoke(data)" />
        </div>
      </template>
    </Column>
  </AsyncDataTable>

  <GlassDialog
    v-model:visible="createVisible"
    :width="createdToken !== null ? '40rem' : '32rem'"
    :closable="!creating"
    :icon="createdToken !== null ? 'pi-check-circle' : 'pi-key'"
    :subtitle="createdToken !== null ? undefined : t('tokens.dlgSubtitle')"
    :title="
      createdToken !== null ? t('tokens.createdTitle') : t('tokens.dlgTitle')
    ">
    <!-- Created: show the token once -->
    <div v-if="createdToken !== null" class="flex flex-col gap-3">
      <div class="flex gap-2 items-center p-1.5 well">
        <code
          class="flex-1 font-code min-w-0 overflow-x-auto px-2 py-1.5 select-all text-ink text-sm whitespace-nowrap">
          {{ createdToken }}
        </code>
        <Button
          class="shrink-0"
          icon="pi pi-copy"
          :aria-label="t('common.copy')"
          :label="t('common.copy')"
          @click="copyToken"></Button>
      </div>
      <p class="flex gap-2 items-center text-warn text-xs">
        <i class="pi pi-exclamation-triangle"></i>
        {{ t("tokens.createdNotice") }}
      </p>
    </div>

    <!-- Create form -->
    <form
      v-else
      id="api-token-form"
      class="flex flex-col gap-5"
      @submit.prevent="submitCreate">
      <Field for="api-token-name" required :label="t('tokens.name')">
        <InputText
          id="api-token-name"
          v-model.trim="form.name"
          maxlength="100"
          :disabled="creating"
          :invalid="nameInvalid"
          :placeholder="t('tokens.namePlaceholder')"
          autofocus
          @input="nameInvalid = false" />
      </Field>
      <fieldset class="form-section">
        <legend>{{ t("tokens.scopes") }}</legend>
        <div class="flex flex-col gap-2">
          <label
            v-for="opt in scopeOptions"
            :key="opt.value"
            class="scope-card"
            :class="{ on: form.scopes.includes(opt.value) }"
            :for="`api-token-scope-${opt.value}`">
            <Checkbox
              v-model="form.scopes"
              :disabled="creating"
              :input-id="`api-token-scope-${opt.value}`"
              :value="opt.value" />
            <span class="flex flex-col min-w-0">
              <code class="font-code font-semibold text-ink text-sm">{{
                opt.value
              }}</code>
              <span class="text-ink-muted text-xs">{{ opt.description }}</span>
            </span>
          </label>
        </div>
      </fieldset>
      <Field for="api-token-expiry" :label="t('tokens.expiration')">
        <Select
          v-model="form.expiresInDays"
          label-id="api-token-expiry"
          option-label="label"
          option-value="value"
          :disabled="creating"
          :options="expiryOptions" />
      </Field>
    </form>

    <template #footer>
      <template v-if="createdToken !== null">
        <Button
          :label="t('common.done')"
          @click="createVisible = false"></Button>
      </template>
      <template v-else>
        <Button
          severity="secondary"
          variant="text"
          :disabled="creating"
          :label="t('common.cancel')"
          @click="createVisible = false"></Button>
        <Button
          form="api-token-form"
          icon="pi pi-key"
          type="submit"
          :label="t('tokens.create')"
          :loading="creating"></Button>
      </template>
    </template>
  </GlassDialog>
</template>

<style scoped>
:deep(.row-muted) td {
  opacity: 0.55;
}
.scope-card {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.625rem 0.875rem;
  border-radius: 14px;
  border: 1px solid var(--hairline);
  background: var(--well);
  cursor: pointer;
  transition:
    border-color var(--dur-fast) ease,
    background-color var(--dur-fast) ease;
}
.scope-card.on {
  border-color: color-mix(in srgb, var(--accent) 55%, transparent);
  background: var(--accent-soft);
}
</style>
