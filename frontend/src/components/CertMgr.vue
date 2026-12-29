<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";
import type {
  CaFilterParams,
  CaInfoDTO,
  CertInfoDTO,
  CertOrderBy,
  CertStatusFilter,
  KeyAlgorithm
} from "@api/types";
import {
  deleteCaCert,
  getAllCaInfo,
  toggleCaAvailability
} from "@api/admin/cert/ca";
import { getAllBindedCaInfo } from "@api/user/cert/ca";
import { deleteSslCert, getAllSslCertInfo } from "@api/user/cert/ssl";
import { certPhase, daysLeft, revocationReasonKey } from "@utils/cert";
import { useConfirm } from "primevue/useconfirm";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("table");

// Properties
const { variant } = defineProps<{ variant: "ca" | "ssl" }>();

/* Services */
const route = useRoute();
const confirm = useConfirm();
const { changes } = useCommandPalette();
const { t, fmtDate, fmtNumber } = useI18n();
const { success, info, error, remove } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Stores */
const { isUser, isAdmin, isSuperadmin } = useUserStore();

/* Reactives */
const loading = ref(false);
/** Row action in progress, "<action>:<uuid>" */
const busyRow = ref<string | null>(null);
/** ?q= comes from the command palette */
const linkedKeyword = () =>
  typeof route.query.q === "string" ? route.query.q : "";
const searchKeyword = ref(linkedKeyword());
const filters = reactive({
  status: null as CertStatusFilter | null,
  algorithm: null as KeyAlgorithm | null,
  type: null as NonNullable<CaFilterParams["type"]> | null,
  available: null as boolean | null
});
const { sortField, sortOrder, sortParams } = useTableSort<CertOrderBy>({
  orderBy: "status",
  isAsc: false
});
const targetCertData = ref<CaInfoDTO | CertInfoDTO>();

const pagination = reactive({
  total: 0,
  first: 0,
  limit: 10,
  data: [] as CaInfoDTO[] | CertInfoDTO[]
});
const dialog = reactive({
  reqNewCert: false,
  uplNewCert: false,
  showInfo: false,
  exportCert: false,
  renewCert: false,
  editComment: false,
  revoke: false,
  deleteCert: false
});

/* Computed */
const canManage = computed(
  () => variant === "ssl" || isAdmin.value || isSuperadmin.value
);
const getCertInfo = computed(() => {
  if (variant === "ca") {
    if (isUser.value) {
      return getAllBindedCaInfo;
    } else {
      return getAllCaInfo;
    }
  } else {
    return getAllSslCertInfo;
  }
});
const statusOptions = computed(() =>
  (["active", "expiring", "expired", "pending"] as const).map((value) => ({
    value,
    label: t(`filter.${value}`)
  }))
);
const algorithmOptions = (["RSA", "EC", "Ed25519"] as const).map((value) => ({
  value,
  label: value
}));
const typeOptions = computed(() =>
  (["root", "intermediate"] as const).map((value) => ({
    value,
    label: t(`filter.${value}`)
  }))
);
const availableOptions = computed(() => [
  { value: true, label: t("filter.enabled") },
  { value: false, label: t("filter.disabled") }
]);
const filterCount = computed(
  () => Object.values(filters).filter((v) => v !== null).length
);
const delCertFn = computed(() =>
  variant === "ca" ? deleteCaCert : deleteSslCert
);

/* Helpers */
const phaseOf = (data: CaInfoDTO | CertInfoDTO) => certPhase(data);
const daysClass = (data: CaInfoDTO | CertInfoDTO) => {
  const p = phaseOf(data);
  return p === "expired"
    ? "text-danger"
    : p === "expiring"
      ? "text-warn font-semibold"
      : "text-ink-muted";
};
/** An imported CA whose issuer is not on this platform */
const isExternal = (data: CaInfoDTO | CertInfoDTO) =>
  "externalIssuer" in data && data.externalIssuer;
const isRevoked = (data: CaInfoDTO | CertInfoDTO) => !!data.revokedAt;
/** Revocable here: SSL certificates, and intermediate CAs (a root cannot be revoked) */
const canRevoke = (data: CaInfoDTO | CertInfoDTO) =>
  canManage.value &&
  !isRevoked(data) &&
  phaseOf(data) !== "expired" &&
  (variant === "ssl" || (data as CaInfoDTO).parentCa !== null);
const open = (
  key: "showInfo" | "exportCert" | "renewCert" | "editComment" | "revoke",
  data: CaInfoDTO | CertInfoDTO
) => {
  targetCertData.value = data;
  dialog[key] = true;
};

/* Actions */
const refresh = async () => {
  loading.value = true;

  try {
    const page = await getCertInfo.value({
      page: pagination.first / pagination.limit + 1,
      limit: pagination.limit,
      keyword:
        searchKeyword.value.length === 0 ? undefined : searchKeyword.value,
      status: filters.status ?? undefined,
      algorithm: filters.algorithm ?? undefined,
      ...(variant === "ca"
        ? {
            type: filters.type ?? undefined,
            available: filters.available ?? undefined
          }
        : {}),
      ...sortParams.value,
      abort: { signal: getSignal() }
    });

    if (isActive.value) {
      pagination.total = page.total;
      pagination.data = page.list ?? [];
    }
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("cert.fetchFailed"));
    }
  }

  loading.value = false;
};

const toFirstPage = () =>
  pagination.first === 0 ? refresh() : (pagination.first = 0);
const clearFilters = () => {
  filters.status = null;
  filters.algorithm = null;
  filters.type = null;
  filters.available = null;
};

/* Watches */
watch(
  () => [pagination.first, pagination.limit],
  () => refresh()
);
watch(sortParams, toFirstPage);
watch(() => ({ ...filters }), toFirstPage);
watchDebounced(searchKeyword, toFirstPage, { debounce: 500 });
watch(
  () => route.query.q,
  (q) => {
    // Leaving the page also clears it
    if (typeof q === "string") {
      searchKeyword.value = q;
    }
  }
);
watch(changes, () => refresh());
usePageMotion({
  target: () => refTable.value?.$el,
  first: () => pagination.first,
  rows: () => pagination.limit,
  data: () => pagination.data,
  loading: () => loading.value
});

/* Actions */
const tryToggleCertAvailable = (data: CaInfoDTO) =>
  confirm.require({
    header: t("cert.toggle.header"),
    message: data.available
      ? t("cert.toggle.disableMessage")
      : t("cert.toggle.enableMessage"),
    icon: data.available ? "pi pi-ban" : "pi pi-check-circle",
    modal: true,
    blockScroll: true,
    acceptProps: {
      severity: data.available ? "danger" : "primary",
      label: data.available ? t("cert.op.disable") : t("cert.op.enable")
    },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      const msg = info(t("cert.toggle.progress"));
      busyRow.value = `toggle:${data.uuid}`;

      try {
        await toggleCaAvailability({ uuid: data.uuid });
        success(t("cert.toggle.done"));
        await refresh();
      } catch (err: unknown) {
        error((err as Error).message, t("cert.toggle.failed"));
      }

      busyRow.value = null;
      remove(msg);
    }
  });

const tryDelCert = (data: CaInfoDTO | CertInfoDTO) => {
  if (variant === "ssl") {
    targetCertData.value = data;
    dialog.deleteCert = true;
    return;
  }
  confirmDelete(data);
};
const confirmDelete = (data: CaInfoDTO | CertInfoDTO) =>
  confirm.require({
    header: t("cert.del.header"),
    message: t("cert.del.message", { name: data.comment }),
    icon: "pi pi-trash",
    modal: true,
    blockScroll: true,
    acceptProps: { severity: "danger", label: t("common.delete") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      const msg = info(t("cert.del.progress"));
      busyRow.value = `delete:${data.uuid}`;

      try {
        await delCertFn.value({ uuid: data.uuid });
        success(t("cert.del.done"));
        await refresh();
      } catch (err: unknown) {
        error((err as Error).message, t("cert.del.failed"));
      }

      busyRow.value = null;
      remove(msg);
    }
  });

/* Hooks */
onBeforeMount(() => refresh());
</script>

<template>
  <Island :padded="false" class="rise">
    <template #title>
      <p class="text-ink-muted text-sm">
        <Transition mode="out-in" name="swap">
          <span :key="pagination.total">{{
            t("cert.total", { n: fmtNumber(pagination.total) })
          }}</span>
        </Transition>
      </p>
    </template>
    <template #actions>
      <IconField class="w-full sm:w-64">
        <InputIcon class="pi pi-search" />
        <InputText
          v-model.trim="searchKeyword"
          class="w-full"
          name="search-keyword"
          size="small"
          :aria-label="t('common.search')"
          :placeholder="t('cert.searchPlaceholder')" />
      </IconField>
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
        v-if="variant === 'ca' && (isAdmin || isSuperadmin)"
        icon="pi pi-upload"
        severity="secondary"
        size="small"
        variant="outlined"
        :label="t('cert.uploadNew')"
        @click="dialog.uplNewCert = true"></Button>
      <Button
        v-if="canManage"
        icon="pi pi-plus"
        size="small"
        :label="t('cert.requestNew')"
        @click="dialog.reqNewCert = true"></Button>
    </template>

    <AsyncDataTable
      v-model:first="pagination.first"
      ref="table"
      v-model:rows="pagination.limit"
      v-model:sort-field="sortField"
      v-model:sort-order="sortOrder"
      class="glass-table reveal"
      data-key="uuid"
      :loading="loading"
      :row-class="
        (data: CaInfoDTO | CertInfoDTO) =>
          (variant === 'ca' && !(data as CaInfoDTO).available) ||
          isRevoked(data)
            ? 'row-muted group'
            : 'group'
      "
      :row-hover="pagination.data.length > 0"
      :rows-per-page-options="[10, 20, 50]"
      :total-records="pagination.total"
      :value="pagination.data"
      lazy
      paginator
      removable-sort
      scrollable>
      <template #header>
        <div class="filter-bar" role="group" :aria-label="t('filter.label')">
          <i class="pi pi-filter text-ink-faint text-xs" aria-hidden="true"></i>
          <FilterSelect
            v-model="filters.status"
            :label="t('filter.status')"
            :options="statusOptions"
            :placeholder="t('filter.anyStatus')" />
          <FilterSelect
            v-model="filters.algorithm"
            :label="t('filter.algorithm')"
            :options="algorithmOptions"
            :placeholder="t('filter.anyAlgorithm')" />
          <template v-if="variant === 'ca'">
            <FilterSelect
              v-model="filters.type"
              :label="t('filter.caType')"
              :options="typeOptions"
              :placeholder="t('filter.anyType')" />
            <FilterSelect
              v-if="isAdmin || isSuperadmin"
              v-model="filters.available"
              :label="t('filter.availability')"
              :options="availableOptions"
              :placeholder="t('filter.anyAvailability')" />
          </template>
          <Transition name="fade">
            <Button
              v-if="filterCount > 0"
              icon="pi pi-filter-slash"
              severity="secondary"
              size="small"
              variant="text"
              :label="t('filter.clear')"
              @click="clearFilters"></Button>
          </Transition>
        </div>
      </template>
      <template #empty>
        <p class="py-10 text-center text-ink-muted text-sm">
          {{ t("cert.empty") }}
        </p>
      </template>

      <!-- Comment column -->
      <Column sort-field="comment" :header="t('cert.col.comment')" sortable>
        <template #body="{ data }">
          <div class="flex gap-1 items-center md:min-w-56">
            <button
              class="hover:text-accent max-w-48 md:max-w-md sm:max-w-xs text-ink text-left font-medium truncate"
              type="button"
              :title="data.comment"
              @click="open('showInfo', data)">
              {{ data.comment }}
            </button>
            <Button
              v-if="canManage"
              v-tooltip.top="t('cert.op.editComment')"
              class="h-7 opacity-0 shrink-0 w-7 focus-visible:opacity-100 group-hover:opacity-100"
              icon="pi pi-pen-to-square"
              severity="secondary"
              size="small"
              variant="text"
              rounded
              :aria-label="t('cert.op.editComment')"
              @click="open('editComment', data)"></Button>
          </div>
          <p class="font-code text-ink-faint text-[0.6875rem]">
            {{ data.algorithm }} {{ data.keySize }} ·
            {{ data.uuid.slice(0, 8) }}
          </p>
          <p class="md:hidden mt-1 num text-xs" :class="daysClass(data)">
            <template v-if="variant === 'ca' && !data.available">
              {{ t("cert.status.disabled") }} ·
            </template>
            <template v-if="isRevoked(data)">
              <span class="text-danger">{{ t("cert.status.revoked") }}</span> ·
            </template>
            <template v-if="phaseOf(data) === 'expired'">
              {{ t("dashboard.runway.expiredAgo", { n: -daysLeft(data) }) }}
            </template>
            <template v-else-if="phaseOf(data) === 'pending'">
              {{ t("cert.status.notYet") }}
            </template>
            <template v-else>
              {{ fmtDate(data.notAfter) }} ·
              {{ t("dashboard.runway.daysLeft", { n: daysLeft(data) }) }}
            </template>
          </p>
        </template>
      </Column>

      <!-- Owner column -->
      <Column
        v-if="variant === 'ca' || isAdmin || isSuperadmin"
        sort-field="owner"
        :header="t('cert.col.owner')"
        sortable
        :pt="{
          headerCell: { class: 'hidden md:table-cell' },
          bodyCell: { class: 'hidden md:table-cell' }
        }">
        <template #body="{ data }">
          <p
            class="max-w-48 text-ink-muted text-sm truncate"
            :title="data.owner">
            {{ data.owner }}
          </p>
        </template>
      </Column>

      <!-- Status column -->
      <Column
        sort-field="status"
        :header="t('cert.col.status')"
        sortable
        :pt="{
          headerCell: { class: 'hidden md:table-cell' },
          bodyCell: { class: 'hidden md:table-cell' }
        }">
        <template #body="{ data }">
          <div class="flex flex-wrap gap-1.5">
            <StatusPill
              v-if="variant === 'ca' && !data.available"
              tone="danger"
              :label="t('cert.status.disabled')" />
            <StatusPill
              v-if="isExternal(data)"
              tone="muted"
              :label="t('cert.status.external')" />
            <StatusPill
              v-else-if="variant === 'ca' && data.parentCa === null"
              tone="accent"
              :label="t('cert.status.root')" />
            <StatusPill
              v-if="variant === 'ca' && !data.allowSubCa"
              tone="muted"
              :label="t('cert.status.leaf')" />
            <StatusPill
              v-if="isRevoked(data)"
              v-tooltip.top="
                t(revocationReasonKey(data.revocationReason)) +
                ' · ' +
                fmtDate(data.revokedAt)
              "
              tone="danger"
              dot
              :label="t('cert.status.revoked')" />
            <StatusPill
              v-else-if="phaseOf(data) === 'pending'"
              tone="muted"
              dot
              :label="t('cert.status.notYet')" />
            <StatusPill
              v-else-if="phaseOf(data) === 'expired'"
              tone="danger"
              dot
              :label="t('cert.status.expired')" />
            <StatusPill
              v-else-if="phaseOf(data) === 'expiring'"
              tone="warn"
              dot
              :label="t('cert.status.expiring')" />
            <StatusPill
              v-else
              tone="success"
              dot
              :label="t('cert.status.active')" />
          </div>
        </template>
      </Column>

      <!-- Expiry column -->
      <Column
        sort-field="notAfter"
        :header="t('cert.col.expires')"
        sortable
        :pt="{
          headerCell: { class: 'hidden md:table-cell' },
          bodyCell: { class: 'hidden md:table-cell' }
        }">
        <template #body="{ data }">
          <p class="num text-ink text-sm whitespace-nowrap">
            {{ fmtDate(data.notAfter) }}
          </p>
          <p class="num text-xs whitespace-nowrap" :class="daysClass(data)">
            <template v-if="phaseOf(data) === 'expired'">
              {{ t("dashboard.runway.expiredAgo", { n: -daysLeft(data) }) }}
            </template>
            <template v-else-if="phaseOf(data) !== 'pending'">
              {{ t("dashboard.runway.daysLeft", { n: daysLeft(data) }) }}
            </template>
          </p>
        </template>
      </Column>

      <!-- Operations column -->
      <Column
        :header="t('cert.col.actions')"
        header-class="sr-only-header"
        :pt="{ bodyCell: { class: 'w-0' } }">
        <template #body="{ data }">
          <div
            class="flex flex-col items-center ops sm:flex-row sm:justify-end">
            <OperationButton
              class="hidden sm:inline-flex"
              icon="pi-info-circle"
              :label="t('cert.op.details')"
              @click="open('showInfo', data)" />
            <OperationButton
              icon="pi-download"
              :label="t('cert.op.export')"
              @click="open('exportCert', data)" />
            <OperationButton
              v-if="canManage"
              icon="pi-sync"
              :blocked="
                isExternal(data)
                  ? t('cert.renewExternal')
                  : isRevoked(data)
                    ? t('cert.renewRevoked')
                    : undefined
              "
              :label="t('cert.op.renew')"
              @click="open('renewCert', data)" />
            <OperationButton
              v-if="variant === 'ca' && (isAdmin || isSuperadmin)"
              :icon="data.available ? 'pi-ban' : 'pi-check-circle'"
              :label="
                data.available ? t('cert.op.disable') : t('cert.op.enable')
              "
              :loading="busyRow === `toggle:${data.uuid}`"
              @click="tryToggleCertAvailable(data)" />
            <template v-if="canManage">
              <span
                class="bg-hairline h-5 hidden mx-1.5 sm:block w-px"
                aria-hidden="true"></span>
              <OperationButton
                v-if="canRevoke(data)"
                icon="pi-ban"
                severity="danger"
                :label="t('cert.op.revoke')"
                @click="open('revoke', data)" />
              <OperationButton
                icon="pi-trash"
                severity="danger"
                :label="t('cert.op.delete')"
                :loading="busyRow === `delete:${data.uuid}`"
                @click="tryDelCert(data)" />
            </template>
          </div>
        </template>
      </Column>
    </AsyncDataTable>
  </Island>

  <!-- Dialogs -->
  <ReqNewCertDlg
    v-model:visible="dialog.reqNewCert"
    :variant="variant"
    @success="refresh" />
  <ImCaDlg v-model:visible="dialog.uplNewCert" @success="refresh" />
  <EditCertCmtDlg
    v-model:visible="dialog.editComment"
    :data="targetCertData"
    :variant="variant"
    @success="refresh" />
  <DispCertInfoDlg
    v-model:visible="dialog.showInfo"
    :data="targetCertData"
    :variant="variant" />
  <ExCertDlg
    v-model:visible="dialog.exportCert"
    :data="targetCertData"
    :variant="variant" />
  <RenewCertDlg
    v-model:visible="dialog.renewCert"
    :data="targetCertData"
    :variant="variant"
    @success="refresh" />
  <RevokeCertDlg
    v-model:visible="dialog.revoke"
    :data="targetCertData"
    :variant="variant"
    @success="refresh" />
  <DelCertDlg
    v-if="variant === 'ssl'"
    v-model:visible="dialog.deleteCert"
    :data="targetCertData as CertInfoDTO | undefined"
    @success="refresh" />
</template>

<style scoped>
:deep(.row-muted) td {
  opacity: 0.6;
}
@media (hover: hover) {
  .ops {
    opacity: 0.55;
    transition: opacity var(--dur-fast) ease;
  }
  :deep(tr:hover) .ops,
  .ops:focus-within {
    opacity: 1;
  }
}
</style>
