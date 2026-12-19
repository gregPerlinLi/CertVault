<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";
import type { ApiTokenDTO } from "@/api/types";
import { getApiTokens, revokeApiToken } from "@/api/user/token";
import { useConfirm } from "primevue/useconfirm";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("table");

/* Services */
const confirm = useConfirm();
const { t, fmtDateTime } = useI18n();
const { success, info, warn, error, remove } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Reactive */
const data = ref<ApiTokenDTO[]>([]);
const loading = ref(false);
const formVisible = ref(false);
const rotateVisible = ref(false);
/** Token being edited or rotated; undefined when creating */
const target = ref<ApiTokenDTO>();
/** A new value to show once, after creating or rotating */
const shownToken = ref<string | null>(null);
const shownTitle = ref("");

/* Rows settle in after loading; changed rows (edit, rotate) fade in again */
usePageMotion({
  target: () => refTable.value?.$el,
  first: () => 0,
  rows: () => 50,
  data: () => data.value,
  loading: () => loading.value
});

/* Helpers */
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
  target.value = undefined;
  formVisible.value = true;
};
const openEdit = (tk: ApiTokenDTO) => {
  target.value = tk;
  formVisible.value = true;
};
const openRotate = (tk: ApiTokenDTO) => {
  target.value = tk;
  rotateVisible.value = true;
};
const showToken = (value: string, title: string) => {
  shownTitle.value = title;
  shownToken.value = value;
  refresh();
};
const onCreated = (v: string) => showToken(v, t("tokens.createdTitle"));
const onRotated = (v: string) => showToken(v, t("tokens.rotatedTitle"));
const onShownVisible = (v: boolean | undefined) => {
  if (!v) {
    shownToken.value = null;
  }
};
const copyToken = async () => {
  if (shownToken.value === null) {
    return;
  }
  try {
    await navigator.clipboard.writeText(shownToken.value);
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
    ref="table"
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
          <TokenScopePills
            :permissions="data.permissions"
            :scopes="data.scopes" />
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
        <TokenScopePills
          :permissions="data.permissions"
          :scopes="data.scopes" />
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
        <p
          v-if="data.rotatedAt"
          class="flex gap-1 items-center num text-ink-faint text-xs whitespace-nowrap">
          <i class="pi pi-sync text-[0.625rem]" aria-hidden="true"></i>
          {{ t("tokens.rotatedAt", { date: fmtDateTime(data.rotatedAt) }) }}
        </p>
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
          <template v-if="!data.revoked">
            <OperationButton
              icon="pi-pencil"
              :label="t('tokens.edit')"
              @click="openEdit(data)" />
            <OperationButton
              icon="pi-sync"
              :label="t('tokens.rotate')"
              @click="openRotate(data)" />
            <OperationButton
              icon="pi-trash"
              severity="danger"
              :label="t('tokens.revoke')"
              @click="tryRevoke(data)" />
          </template>
        </div>
      </template>
    </Column>
  </AsyncDataTable>

  <ApiTokenFormDlg
    v-model:visible="formVisible"
    :token="target"
    @created="onCreated"
    @saved="refresh" />
  <RotateApiTokenDlg
    v-model:visible="rotateVisible"
    :token="target"
    @rotated="onRotated" />

  <!-- A new token value, shown once -->
  <GlassDialog
    :visible="shownToken !== null"
    icon="pi-check-circle"
    width="40rem"
    :title="shownTitle"
    @update:visible="onShownVisible">
    <div class="flex flex-col gap-3 token-reveal">
      <div class="flex gap-2 items-center p-1.5 well">
        <code
          class="flex-1 font-code min-w-0 overflow-x-auto px-2 py-1.5 select-all text-ink text-sm whitespace-nowrap">
          {{ shownToken }}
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
    <template #footer>
      <Button :label="t('common.done')" @click="shownToken = null"></Button>
    </template>
  </GlassDialog>
</template>

<style scoped>
/* The new value draws the eye once: it slides in and the field glows briefly */
.token-reveal .well {
  animation:
    reveal var(--dur) var(--ease-out) both,
    glow 1.4s var(--ease-out) 0.15s both;
}
.token-reveal > p {
  animation: reveal var(--dur) var(--ease-out) 80ms both;
}
@keyframes reveal {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
}
@keyframes glow {
  from {
    box-shadow: 0 0 0 3px color-mix(in srgb, var(--accent) 45%, transparent);
  }
  to {
    box-shadow: 0 0 0 3px transparent;
  }
}
:deep(.row-muted) td {
  opacity: 0.55;
}
</style>
