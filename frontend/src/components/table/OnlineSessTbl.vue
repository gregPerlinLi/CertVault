<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";
import type { AbortOption, LoginRecordDTO, PageVO } from "@/api/types";
import { forceLogoutSession } from "@/api/user/user";
import { parseIpRegion } from "@/utils";
import { useConfirm } from "primevue/useconfirm";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("table");

/* Models */
const data = defineModel<LoginRecordDTO[]>("data", { default: () => [] });
const selection = defineModel<LoginRecordDTO[]>("selection", {
  default: () => []
});
const loading = defineModel<boolean>("loading", { default: false });

// Properties
const props = defineProps<{
  fetchFn: (
    abort?: AbortOption
  ) => PageVO<LoginRecordDTO> | Promise<PageVO<LoginRecordDTO>>;
  signOutAllFn: (abort?: AbortOption) => void | Promise<void>;
}>();

/* Services */
const confirm = useConfirm();
const { t, fmtDateTime } = useI18n();
const { success, info, error, remove } = useNotify();
const { isActive, getSignal, reset, cancel } = useAsyncGuard();

/* Reactive */
const selectionFlags = ref<boolean[]>([]);
const busy = reactive({
  signOutSel: false,
  signOutAll: false
});

/* Computed */
const hasCurrent = computed(
  () => !data.value.every(({ isCurrentSession }) => !isCurrentSession)
);
const canSignOutSel = computed(
  () =>
    selectionFlags.value
      .slice(0, -1)
      .reduce((prev, cur) => (cur ? prev + 1 : prev), 0) > 0
);

/* Actions */
const resetStates = () => {
  data.value = [];
  selection.value = [];
  loading.value = false;
};
const refresh = async () => {
  // Keep the current rows under the loading mask until the new ones arrive
  loading.value = true;

  try {
    const page = await props.fetchFn({ signal: getSignal() });

    if (isActive.value) {
      selection.value = [];
      data.value = page.list ?? [];
      selectionFlags.value = Array(data.value.length + 1).fill(false);
    }
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("sessions.fetchOnlineFailed"));
    }
  }

  loading.value = false;
};
const trySignOutSelected = () => {
  confirm.require({
    header: t("sessions.selHeader"),
    message: t("sessions.selMessage"),
    icon: "pi pi-sign-out",
    modal: true,
    acceptProps: { severity: "danger", label: t("sessions.signOutSelected") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      busy.signOutSel = true;
      const msg = info(t("sessions.progress"));

      try {
        await Promise.allSettled(
          selection.value.map(({ uuid }) => forceLogoutSession({ uuid }))
        );
        success(t("sessions.done"));
      } catch (err: unknown) {
        error((err as Error).message, t("sessions.failed"));
      }

      refresh();
      remove(msg);
      busy.signOutSel = false;
    }
  });
};
const trySignOutAll = () =>
  confirm.require({
    header: t("sessions.allHeader"),
    message: t("sessions.allMessage"),
    icon: "pi pi-sign-out",
    modal: true,
    acceptProps: { severity: "danger", label: t("sessions.signOutAll") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      busy.signOutAll = true;
      const msg = info(t("sessions.progress"));

      try {
        await props.signOutAllFn({ signal: getSignal() });
        success(t("sessions.doneAll"));
      } catch (err: unknown) {
        error((err as Error).message, t("sessions.failed"));
      }

      remove(msg);
      busy.signOutAll = false;
    }
  });

/* Watches */
watch(
  selectionFlags,
  (newValue) => {
    selection.value = data.value.filter((_, idx) => newValue[idx]);
  },
  { deep: true }
);

/* Rows settle in after loading */
usePageMotion({
  target: () => refTable.value?.$el,
  first: () => 0,
  rows: () => 50,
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
    :row-class="
      (d: LoginRecordDTO) => (d.isCurrentSession ? 'row-current' : '')
    "
    :row-hover="data.length > 0"
    :value="data"
    removable-sort
    scrollable>
    <template #header>
      <div class="flex flex-wrap gap-2 items-center justify-end">
        <Button
          v-tooltip.bottom="t('common.refresh')"
          class="mr-auto"
          icon="pi pi-refresh"
          severity="secondary"
          size="small"
          variant="text"
          rounded
          :aria-label="t('common.refresh')"
          :loading="loading"
          @click="refresh"></Button>
        <Button
          icon="pi pi-sign-out"
          severity="danger"
          size="small"
          variant="text"
          :disabled="!canSignOutSel"
          :label="t('sessions.signOutSelected')"
          :loading="busy.signOutSel"
          @click="trySignOutSelected()"></Button>
        <Button
          icon="pi pi-power-off"
          severity="danger"
          size="small"
          variant="outlined"
          :disabled="data.length === 0"
          :label="t('sessions.signOutAll')"
          :loading="busy.signOutAll"
          @click="trySignOutAll()"></Button>
      </div>
    </template>
    <template #empty>
      <p class="py-8 text-center text-ink-muted text-sm">
        {{ t("sessions.empty") }}
      </p>
    </template>
    <Column class="w-0">
      <template #header>
        <Checkbox
          v-model="selectionFlags[selectionFlags.length - 1]"
          :aria-label="t('sessions.signOutSelected')"
          @change="
            () => {
              if (selectionFlags[selectionFlags.length - 1]) {
                selectionFlags = Array(selectionFlags.length)
                  .fill(true)
                  .map((_, idx) =>
                    idx < selectionFlags.length - 1 &&
                    data[idx].isCurrentSession
                      ? false
                      : true
                  );
              } else {
                selectionFlags = Array(selectionFlags.length).fill(false);
              }
            }
          "
          binary />
      </template>
      <template #body="{ data, index }">
        <Checkbox v-if="data.isCurrentSession" :disabled="true" binary />
        <Checkbox
          v-else
          v-model="selectionFlags[index]"
          @change="
            () => {
              const cnt = selectionFlags
                .slice(0, -1)
                .reduce((cnt, cur) => (cur ? cnt + 1 : cnt), 0);
              if (cnt === selectionFlags.length - (hasCurrent ? 2 : 1)) {
                selectionFlags[selectionFlags.length - 1] = true;
              } else {
                selectionFlags[selectionFlags.length - 1] = false;
              }
            }
          "
          binary />
      </template>
    </Column>
    <Column field="loginTime" :header="t('sessions.loginTime')" sortable>
      <template #body="{ data }">
        <div
          class="flex flex-wrap gap-x-2 gap-y-1 items-center md:flex-nowrap md:whitespace-nowrap">
          <span class="num text-ink text-sm whitespace-nowrap">{{
            fmtDateTime(data.loginTime)
          }}</span>
          <StatusPill
            v-if="data.isCurrentSession"
            tone="success"
            dot
            :label="t('sessions.current')" />
        </div>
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

<style scoped>
:deep(tr.row-current) {
  background: var(--success-soft) !important;
}
</style>
