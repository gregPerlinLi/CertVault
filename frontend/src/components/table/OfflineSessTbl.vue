<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";
import type { AbortOption, LoginRecordDTO, PageVO } from "@/api/types";
import { parseIpRegion } from "@/utils";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("table");

/* Models */
const data = defineModel<LoginRecordDTO[]>("data", { default: () => [] });
const loading = defineModel<boolean>("loading", { default: false });

// Properties
const props = defineProps<{
  fetchFn: (
    abort?: AbortOption
  ) => PageVO<LoginRecordDTO> | Promise<PageVO<LoginRecordDTO>>;
}>();

/* Services */
const { t, fmtDateTime } = useI18n();
const { error } = useNotify();
const { isActive, getSignal, reset, cancel } = useAsyncGuard();

/* Actions */
const resetStates = () => {
  data.value = [];
  loading.value = false;
};
const refresh = async () => {
  // Keep the current rows under the loading mask until the new ones arrive
  loading.value = true;

  try {
    const page = await props.fetchFn({ signal: getSignal() });

    if (isActive.value) {
      data.value = page.list ?? [];
    }
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("sessions.fetchOfflineFailed"));
    }
  }

  loading.value = false;
};

/* Rows settle in after loading */
usePageMotion({
  target: () => refTable.value?.$el,
  first: () => 0,
  rows: () => 20,
  data: () => data.value,
  loading: () => loading.value
});

/* Exposes */
defineExpose({
  refresh,
  resetStates,
  reset,
  cancel
});
</script>

<template>
  <AsyncDataTable
    class="reveal"
    ref="table"
    data-key="uuid"
    :loading="loading"
    :row-hover="data.length > 0"
    :value="data"
    removable-sort
    scrollable>
    <template #header>
      <div class="flex justify-start">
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
      </div>
    </template>
    <template #empty>
      <p class="py-8 text-center text-ink-muted text-sm">
        {{ t("sessions.empty") }}
      </p>
    </template>
    <Column field="loginTime" :header="t('sessions.loginTime')" sortable>
      <template #body="{ data }">
        <span class="num text-ink text-sm whitespace-nowrap">
          {{ fmtDateTime(data.loginTime) }}
        </span>
        <p class="md:hidden mt-0.5 text-ink-faint text-xs">
          <span class="font-code">{{ data.ipAddress }}</span> ·
          {{ data.platform }} · {{ data.browser }}
        </p>
      </template>
    </Column>
    <Column
      field="ipAddress"
      :header="t('sessions.ip')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <p class="font-code text-ink text-sm whitespace-nowrap">
          {{ data.ipAddress }}
        </p>
        <p
          class="max-w-64 text-ink-faint text-xs truncate"
          :title="parseIpRegion(data)">
          {{ parseIpRegion(data) }}
        </p>
      </template>
    </Column>
    <Column
      field="platform"
      :header="t('sessions.platform')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <p class="text-ink text-sm whitespace-nowrap">{{ data.platform }}</p>
        <p class="text-ink-faint text-xs whitespace-nowrap">{{ data.os }}</p>
      </template>
    </Column>
    <Column
      field="browser"
      :header="t('sessions.browser')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }">
        <span class="text-ink-muted text-sm whitespace-nowrap">{{
          data.browser
        }}</span>
      </template>
    </Column>
  </AsyncDataTable>
</template>
