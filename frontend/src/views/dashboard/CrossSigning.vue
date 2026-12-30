<script setup lang="ts">
// Cross-signing: start one, answer requests of other admins, sign what was approved
import type { ComponentPublicInstance } from "vue";
import type { CrossRequestDTO, CrossRequestStatus } from "@api/types";
import { cancelCrossRequest, getCrossRequests } from "@api/admin/cert/cross";
import { useConfirm } from "primevue/useconfirm";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("request-table");

/* Services */
const confirm = useConfirm();
const { t, fmtDateTime } = useI18n();
const { success, error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();
const { refresh: refreshMessages } = useMessages();

/* Reactive */
const table = reactive({
  data: [] as CrossRequestDTO[],
  total: 0,
  first: 0,
  rows: 10,
  open: false,
  loading: false
});
const busyRow = ref<string | null>(null);
const creating = ref(false);
const answering = ref(false);
const mode = ref<"approve" | "reject" | "sign">("approve");
const target = ref<CrossRequestDTO>();
const filterOptions = computed(() => [
  { value: false, label: t("cross.filterAll") },
  { value: true, label: t("cross.filterOpen") }
]);

usePageMotion({
  target: () => refTable.value?.$el,
  first: () => table.first,
  rows: () => table.rows,
  data: () => table.data,
  loading: () => table.loading
});

/* Helpers */
const tone = (s: CrossRequestStatus) =>
  s === "PENDING"
    ? "warn"
    : s === "APPROVED"
      ? "accent"
      : s === "USED"
        ? "success"
        : s === "REJECTED"
          ? "danger"
          : "muted";

/* Actions */
const refresh = async () => {
  table.loading = true;
  try {
    const page = await getCrossRequests({
      open: table.open,
      page: Math.floor(table.first / table.rows) + 1,
      limit: table.rows,
      abort: { signal: getSignal() }
    });
    table.total = page.total;
    table.data = page.list ?? [];
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("cross.loadFailed"));
    }
  }
  table.loading = false;
};
const answer = (r: CrossRequestDTO, m: typeof mode.value) => {
  target.value = r;
  mode.value = m;
  answering.value = true;
};
const tryCancel = (r: CrossRequestDTO) =>
  confirm.require({
    header: t("cross.cancelHeader"),
    message: t("cross.cancelMessage"),
    icon: "pi pi-times",
    modal: true,
    acceptProps: { severity: "danger", label: t("cross.cancel") },
    rejectProps: { severity: "secondary" },
    accept: async () => {
      busyRow.value = r.uuid;
      try {
        await cancelCrossRequest({ uuid: r.uuid });
        success(t("cross.cancelled"));
      } catch (err: unknown) {
        error((err as Error).message, t("cross.failed"));
      }
      await refresh();
      busyRow.value = null;
    }
  });

/* Watches */
watch(() => [table.first, table.rows], refresh);
watch(
  () => table.open,
  () => (table.first === 0 ? refresh() : (table.first = 0))
);
onMounted(refresh);
</script>

<template>
  <div class="flex flex-col gap-4">
    <Island
      class="rise"
      :description="t('cross.intro')"
      :title="t('nav.cross')">
      <template #actions>
        <Button
          icon="pi pi-plus"
          :label="t('cross.new')"
          @click="creating = true"></Button>
      </template>
      <ul class="gap-3 grid grid-cols-1 md:grid-cols-2">
        <li
          v-for="k in ['newRoot', 'intermediate'] as const"
          :key="k"
          class="px-4 py-3 well">
          <p class="font-medium text-ink text-sm">
            {{ t(`cross.uses.${k}.title`) }}
          </p>
          <p class="mt-0.5 text-ink-muted text-sm">
            {{ t(`cross.uses.${k}.body`) }}
          </p>
        </li>
      </ul>
    </Island>

    <Island
      class="rise"
      style="--i: 1"
      :description="t('cross.requestsDesc')"
      :padded="false"
      :title="t('cross.requests')">
      <AsyncDataTable
        ref="request-table"
        v-model:first="table.first"
        v-model:rows="table.rows"
        data-key="uuid"
        lazy
        scrollable
        :loading="table.loading"
        :paginator="table.total > table.rows"
        :row-hover="table.data.length > 0"
        :total-records="table.total"
        :value="table.data">
        <template #header>
          <div class="flex gap-2 items-center justify-between">
            <SlideSelect
              v-model="table.open"
              option-label="label"
              option-value="value"
              size="small"
              :allow-empty="false"
              :aria-label="t('cross.requests')"
              :options="filterOptions" />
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
          </div>
        </template>
        <template #empty>
          <p class="py-8 text-center text-ink-muted text-sm">
            {{ t("cross.empty") }}
          </p>
        </template>
        <Column :header="t('cross.col.cas')">
          <template #body="{ data }">
            <p class="font-medium max-w-72 text-ink truncate">
              {{ data.subject?.comment ?? "—" }}
            </p>
            <p class="max-w-72 text-ink-muted text-xs truncate">
              {{ t("cross.signedBy", { name: data.issuer?.comment ?? "—" }) }}
              · {{ t("common.days", { n: data.expiry }) }}
            </p>
            <div class="flex flex-wrap gap-2 items-center md:hidden mt-1.5">
              <StatusPill
                dot
                :label="t(`cross.status.${data.status as CrossRequestStatus}`)"
                :tone="tone(data.status)" />
              <span class="text-ink-faint text-xs">{{ data.requestedBy }}</span>
            </div>
          </template>
        </Column>
        <Column
          :header="t('cross.col.requester')"
          :pt="{
            headerCell: { class: 'hidden md:table-cell' },
            bodyCell: { class: 'hidden md:table-cell' }
          }">
          <template #body="{ data }">
            <p class="text-ink text-sm">{{ data.requestedBy }}</p>
            <p class="num text-ink-faint text-xs whitespace-nowrap">
              {{ fmtDateTime(data.createdAt) }}
            </p>
          </template>
        </Column>
        <Column
          :header="t('cross.col.status')"
          :pt="{
            headerCell: { class: 'hidden md:table-cell' },
            bodyCell: { class: 'hidden md:table-cell' }
          }">
          <template #body="{ data }">
            <StatusPill
              dot
              :label="t(`cross.status.${data.status as CrossRequestStatus}`)"
              :tone="tone(data.status)" />
            <p
              v-if="data.decidedBy"
              class="max-w-56 mt-1 text-ink-faint text-xs truncate"
              :title="data.decisionNote ?? undefined">
              {{ data.decidedBy
              }}{{ data.decisionNote ? ` · ${data.decisionNote}` : "" }}
            </p>
            <p
              v-else-if="data.canDecide || data.canCancel"
              class="mt-1 num text-ink-faint text-xs whitespace-nowrap">
              {{ t("cross.openUntil", { date: fmtDateTime(data.expiresAt) }) }}
            </p>
          </template>
        </Column>
        <Column :pt="{ bodyCell: { class: 'w-0' } }">
          <template #body="{ data }">
            <div class="flex gap-1 items-center justify-end">
              <Button
                v-if="data.canSign"
                class="shrink-0 whitespace-nowrap"
                size="small"
                :label="t('cross.actions.sign')"
                @click="answer(data, 'sign')"></Button>
              <OperationButton
                v-if="data.canDecide && data.status === 'PENDING'"
                icon="pi-check"
                :label="t('cross.actions.approve')"
                @click="answer(data, 'approve')" />
              <OperationButton
                v-if="data.canDecide"
                icon="pi-times"
                severity="danger"
                :label="
                  data.status === 'APPROVED'
                    ? t('cross.withdraw')
                    : t('cross.actions.reject')
                "
                @click="answer(data, 'reject')" />
              <OperationButton
                v-if="data.canCancel"
                icon="pi-trash"
                severity="danger"
                :label="t('cross.cancel')"
                :loading="busyRow === data.uuid"
                @click="tryCancel(data)" />
            </div>
          </template>
        </Column>
      </AsyncDataTable>
    </Island>
  </div>

  <CrossSignDlg v-model:visible="creating" @success="refresh" />
  <CrossRequestDlg
    v-model:visible="answering"
    :mode="mode"
    :request="target"
    @success="
      refresh();
      refreshMessages();
    " />
</template>
