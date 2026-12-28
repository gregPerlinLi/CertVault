<script setup lang="ts">
// Applications authorized through OAuth: the user's own, or everyone's for superadmins
import type { ComponentPublicInstance } from "vue";
import type { ApiTokenPermission, OAuthAppDTO } from "@api/types";
import { getOAuthApps, revokeOAuthApp } from "@api/user/oauth";
import { getAllOAuthApps, revokeAnyOAuthApp } from "@api/superadmin/oauth";
import { permissionKey } from "@utils/token-permissions";
import { useConfirm } from "primevue/useconfirm";

const { scope } = defineProps<{ scope: "own" | "all" }>();
const isAll = scope === "all";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("app-table");

/* Services */
const confirm = useConfirm();
const { t, fmtDateTime, fmtNumber } = useI18n();
const { success, info, error, remove } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Reactive */
const table = reactive({
  data: [] as OAuthAppDTO[],
  total: 0,
  first: 0,
  rows: 10,
  keyword: "",
  loading: false
});
const busyRow = ref<string | null>(null);

usePageMotion({
  target: () => refTable.value?.$el,
  first: () => table.first,
  rows: () => table.rows,
  data: () => table.data,
  loading: () => table.loading
});

/* Helpers */
const names = (scopes: ApiTokenPermission[]) =>
  scopes
    .map((p) => t(`tokens.perm.${permissionKey(p)}`))
    .join(t("tokens.listSep"));

/* Actions */
const refresh = async () => {
  table.loading = true;
  try {
    const page = await (isAll ? getAllOAuthApps : getOAuthApps)({
      page: Math.floor(table.first / table.rows) + 1,
      limit: table.rows,
      keyword: table.keyword || undefined,
      abort: { signal: getSignal() }
    });
    table.total = page.total;
    table.data = page.list ?? [];
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("oauth.apps.fetchFailed"));
    }
  }
  table.loading = false;
};
const tryRevoke = (app: OAuthAppDTO) =>
  confirm.require({
    header: t("oauth.apps.revokeHeader"),
    message: t("oauth.apps.revokeMessage", { name: app.clientName }),
    icon: "pi pi-ban",
    modal: true,
    acceptProps: { severity: "danger", label: t("oauth.apps.revoke") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      const msg = info(t("oauth.apps.revokeProgress"));
      busyRow.value = app.id;
      try {
        await (isAll ? revokeAnyOAuthApp : revokeOAuthApp)({ id: app.id });
        success(t("oauth.apps.revokeDone"));
      } catch (err: unknown) {
        error((err as Error).message, t("oauth.apps.revokeFailed"));
      }
      remove(msg);
      await refresh();
      busyRow.value = null;
    }
  });

/* Watches */
watch(() => [table.first, table.rows], refresh);
watchDebounced(
  () => table.keyword,
  () => (table.first === 0 ? refresh() : (table.first = 0)),
  { debounce: 500 }
);

/* Exposes */
defineExpose({ refresh });
</script>

<template>
  <AsyncDataTable
    ref="app-table"
    v-model:first="table.first"
    v-model:rows="table.rows"
    class="reveal"
    data-key="id"
    lazy
    scrollable
    :loading="table.loading"
    :paginator="isAll || table.total > table.rows"
    :row-hover="table.data.length > 0"
    :rows-per-page-options="[10, 20, 50]"
    :total-records="table.total"
    :value="table.data">
    <template #header>
      <div class="flex flex-wrap gap-3 items-center">
        <Button
          v-tooltip.bottom="t('common.refresh')"
          icon="pi pi-refresh"
          severity="secondary"
          size="small"
          variant="text"
          rounded
          :aria-label="t('common.refresh')"
          :loading="table.loading"
          @click="refresh"></Button>
        <p v-if="isAll" class="mr-auto text-ink-muted text-sm">
          <Transition mode="out-in" name="swap">
            <span :key="table.total">{{
              t("sessionsAdmin.total", { n: fmtNumber(table.total) })
            }}</span>
          </Transition>
        </p>
        <IconField v-if="isAll" class="w-full sm:w-64">
          <InputIcon class="pi pi-search" />
          <InputText
            v-model.trim="table.keyword"
            class="w-full"
            size="small"
            :aria-label="t('oauth.apps.search')"
            :placeholder="t('oauth.apps.search')" />
        </IconField>
      </div>
    </template>
    <template #empty>
      <p class="py-8 text-center text-ink-muted text-sm">
        {{ t("oauth.apps.empty") }}
      </p>
    </template>
    <Column :header="t('oauth.apps.app')">
      <template #body="{ data }">
        <p
          class="font-medium max-w-56 text-ink truncate"
          :title="data.clientName">
          {{ data.clientName }}
        </p>
        <p class="text-ink-faint text-xs">
          {{
            data.official
              ? t("oauth.official")
              : (data.clientHost ?? t("oauth.unverified"))
          }}
        </p>
        <p v-if="isAll" class="md:hidden text-ink-muted text-xs">
          {{ t("sessionsAdmin.owner") }}: {{ data.owner }}
        </p>
        <p class="md:hidden mt-1 text-ink-muted text-xs">
          {{ names(data.scopes) }}
        </p>
      </template>
    </Column>
    <Column
      v-if="isAll"
      :header="t('sessionsAdmin.owner')"
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <span class="text-ink text-sm whitespace-nowrap">{{ data.owner }}</span>
      </template>
    </Column>
    <Column
      :header="t('tokens.scopes')"
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <p class="max-w-72 text-ink-muted text-xs/5">
          {{ names(data.scopes) }}
        </p>
      </template>
    </Column>
    <Column
      :header="t('oauth.apps.authorized')"
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <p class="num text-ink-muted text-sm whitespace-nowrap">
          {{ fmtDateTime(data.authorizedAt) }}
        </p>
        <p v-if="data.requestIp" class="font-code text-ink-faint text-xs">
          {{ data.requestIp }}
        </p>
      </template>
    </Column>
    <Column
      :header="t('tokens.lastUsed')"
      :pt="{
        headerCell: { class: 'hidden lg:table-cell' },
        bodyCell: { class: 'hidden lg:table-cell' }
      }">
      <template #body="{ data }">
        <span class="num text-ink-muted text-sm whitespace-nowrap">
          {{
            data.lastUsedAt ? fmtDateTime(data.lastUsedAt) : t("common.never")
          }}
        </span>
      </template>
    </Column>
    <Column :pt="{ bodyCell: { class: 'w-0' } }">
      <template #body="{ data }">
        <div class="flex justify-end">
          <OperationButton
            icon="pi-ban"
            severity="danger"
            :label="t('oauth.apps.revoke')"
            :loading="busyRow === data.id"
            @click="tryRevoke(data)" />
        </div>
      </template>
    </Column>
  </AsyncDataTable>
</template>
