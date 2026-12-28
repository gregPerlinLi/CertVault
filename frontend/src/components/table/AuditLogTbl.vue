<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";
import type {
  AuditAction,
  AuditCategory,
  AuditClient,
  AuditLogDTO,
  AuditRisk
} from "@api/types";
import type { AuditFilterParams } from "@api/superadmin/audit";
import { exportAuditLogs, getAuditLogs } from "@api/superadmin/audit";
import { getOwnAuditLogs } from "@api/user/audit";
import { saveFile } from "@utils/index";
import {
  auditActions,
  auditCategories,
  auditClients,
  auditRisks,
  useAuditFormat
} from "@/composables/audit";

// Properties: "all" is the superadmin view, "own" the user's scoped view
const { scope } = defineProps<{ scope: "all" | "own" }>();

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("audit-table");

/* Services */
const { t, fmtDateTime, fmtNumber } = useI18n();
const { success, info, error, remove } = useNotify();
const guard = useAsyncGuard();
const fmt = useAuditFormat();
const { roleName } = useUserStore();

const isAll = scope === "all";

/* Filters */
type RangeKey = "d1" | "d7" | "d30" | "d180" | "custom";
const RANGE_DAYS: Record<Exclude<RangeKey, "custom">, number> = {
  d1: 1,
  d7: 7,
  d30: 30,
  d180: 180
};
const filters = reactive({
  range: "d7" as RangeKey,
  custom: null as (Date | null)[] | null,
  actor: "",
  ip: "",
  keyword: "",
  category: null as AuditCategory | null,
  action: null as AuditAction | null,
  risk: null as AuditRisk | null,
  success: null as boolean | null,
  client: null as AuditClient | null
});
const rangeOptions = computed(() => [
  ...(["d1", "d7", "d30", "d180"] as const).map((value) => ({
    value,
    label: t(`audit.ranges.${value}`)
  })),
  { value: "custom" as const, label: t("audit.rangeCustom") }
]);
const categoryOptions = computed(() =>
  auditCategories.map((value) => ({ value, label: fmt.categoryLabel(value) }))
);
const actionOptions = computed(() =>
  (filters.category === null
    ? auditCategories.flatMap((c) => auditActions[c])
    : auditActions[filters.category]
  ).map((value) => ({ value, label: fmt.actionLabel(value) }))
);
const riskOptions = computed(() =>
  auditRisks.map((value) => ({ value, label: fmt.riskLabel(value) }))
);
const clientOptions = computed(() =>
  auditClients.map((value) => ({ value, label: fmt.clientLabel(value) }))
);
const resultOptions = computed(() => [
  { value: true, label: t("audit.success") },
  { value: false, label: t("audit.failed") }
]);
const hasFilters = computed(
  () =>
    filters.actor !== "" ||
    filters.ip !== "" ||
    filters.keyword !== "" ||
    filters.category !== null ||
    filters.action !== null ||
    filters.risk !== null ||
    filters.success !== null ||
    filters.client !== null
);
const clearFilters = () => {
  filters.actor = "";
  filters.ip = "";
  filters.keyword = "";
  filters.category = null;
  filters.action = null;
  filters.risk = null;
  filters.success = null;
  filters.client = null;
};

/** Current filters as request parameters */
const filterParams = (): AuditFilterParams => {
  let from: Date | undefined;
  let to: Date | undefined;
  if (filters.range === "custom") {
    const [start, end] = filters.custom ?? [];
    if (start) {
      from = new Date(start);
      from.setHours(0, 0, 0, 0);
    }
    if (end ?? start) {
      to = new Date((end ?? start)!);
      to.setHours(24, 0, 0, 0);
    }
  } else {
    from = new Date(Date.now() - RANGE_DAYS[filters.range] * 86400_000);
  }
  return {
    from: from?.toISOString(),
    to: to?.toISOString(),
    actor: isAll ? filters.actor || undefined : undefined,
    ip: isAll ? filters.ip || undefined : undefined,
    keyword: filters.keyword || undefined,
    category: filters.category ?? undefined,
    action: filters.action ?? undefined,
    risk: filters.risk ?? undefined,
    success: filters.success ?? undefined,
    client: isAll ? (filters.client ?? undefined) : undefined
  };
};

/* Table */
const table = reactive({
  data: [] as AuditLogDTO[],
  total: 0,
  first: 0,
  rows: 20,
  loading: false
});
const sort = useTableSort<"time" | "actor">({ orderBy: "time", isAsc: false });
const refresh = async () => {
  table.loading = true;
  try {
    const common = {
      ...filterParams(),
      page: Math.floor(table.first / table.rows) + 1,
      limit: table.rows,
      abort: { signal: guard.getSignal() }
    };
    const page = isAll
      ? await getAuditLogs({ ...common, ...sort.sortParams.value })
      : await getOwnAuditLogs(common);
    table.total = page.total;
    table.data = page.list ?? [];
  } catch (err: unknown) {
    if (guard.isActive.value) {
      table.total = 0;
      table.data = [];
      error((err as Error).message, t("audit.fetchFailed"));
    }
  }
  table.loading = false;
};
const toFirstPage = () => (table.first === 0 ? refresh() : (table.first = 0));
watch(() => [table.first, table.rows], refresh);
watch(
  () => [
    filters.range,
    filters.custom,
    filters.category,
    filters.action,
    filters.risk,
    filters.success,
    filters.client,
    sort.sortParams.value
  ],
  toFirstPage
);
watchDebounced(
  () => [filters.actor, filters.ip, filters.keyword],
  toFirstPage,
  { debounce: 500 }
);
watch(
  () => filters.category,
  (c) => {
    if (
      c !== null &&
      filters.action !== null &&
      !auditActions[c].includes(filters.action)
    ) {
      filters.action = null;
    }
  }
);
usePageMotion({
  target: () => refTable.value?.$el,
  first: () => table.first,
  rows: () => table.rows,
  data: () => table.data,
  loading: () => table.loading
});

/* Click to filter */
const filterAction = (e: AuditLogDTO) => {
  filters.category = e.category;
  filters.action = e.action;
};
const filterActor = (e: AuditLogDTO) => (filters.actor = e.actor ?? "");
const filterIp = (e: AuditLogDTO) => (filters.ip = e.ip ?? "");
const filterTarget = (e: AuditLogDTO) =>
  (filters.keyword = e.targetId ?? e.targetName ?? "");

/* Details */
/** The entry shown; kept while the drawer slides out, so it does not empty first */
const selected = ref<AuditLogDTO | null>(null);
const drawer = ref(false);
const openDetails = (e: AuditLogDTO) => {
  selected.value = e;
  drawer.value = true;
};
const detailEntries = computed(() =>
  Object.entries(selected.value?.detail ?? {}).map(([k, v]) => ({
    key: k,
    value: typeof v === "string" ? v : JSON.stringify(v)
  }))
);
const attempts = (e: AuditLogDTO) => {
  const n = e.detail?.count;
  return typeof n === "number" && n > 1 ? t("audit.count", { n }) : null;
};

/* Export */
const exporting = ref(false);
const doExport = async (format: "csv" | "json") => {
  exporting.value = true;
  const msg = info(t("audit.exporting"));
  try {
    const { name, blob } = await exportAuditLogs(format, filterParams());
    saveFile(name, blob);
    success(t("audit.exported"));
  } catch (err: unknown) {
    error((err as Error).message, t("audit.exportFailed"));
  }
  remove(msg);
  exporting.value = false;
};
const exportMenu = useTemplateRef<{ toggle: (ev: Event) => void }>(
  "export-menu"
);
const exportItems = computed(() => [
  {
    label: t("audit.exportCsv"),
    icon: "pi pi-file",
    command: () => doExport("csv")
  },
  {
    label: t("audit.exportJson"),
    icon: "pi pi-code",
    command: () => doExport("json")
  }
]);

/* Exposes */
defineExpose({ refresh });

/* Hooks */
onMounted(refresh);
</script>

<template>
  <div class="flex flex-col">
    <AsyncDataTable
      class="reveal"
      v-model:first="table.first"
      ref="audit-table"
      v-model:rows="table.rows"
      v-model:sort-field="sort.sortField.value"
      v-model:sort-order="sort.sortOrder.value"
      data-key="uuid"
      :loading="table.loading"
      :row-hover="table.data.length > 0"
      :rows-per-page-options="[20, 50, 100]"
      :total-records="table.total"
      :value="table.data"
      lazy
      paginator
      removable-sort
      scrollable>
      <template #header>
        <div class="flex flex-col gap-3">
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
            <p class="mr-auto text-ink-muted text-sm" aria-live="polite">
              <Transition mode="out-in" name="swap">
                <span :key="table.total">{{
                  t("audit.total", { n: fmtNumber(table.total) })
                }}</span>
              </Transition>
            </p>
            <div class="max-w-full overflow-x-auto">
              <SlideSelect
                v-model="filters.range"
                option-label="label"
                option-value="value"
                size="small"
                :allow-empty="false"
                :aria-label="t('audit.range')"
                :options="rangeOptions" />
            </div>
            <Transition name="fade">
              <DatePicker
                v-if="filters.range === 'custom'"
                v-model="filters.custom"
                class="w-full sm:w-60"
                selection-mode="range"
                size="small"
                :aria-label="t('audit.range')"
                :manual-input="false"
                :max-date="new Date()"
                :placeholder="t('audit.rangePlaceholder')"
                show-icon />
            </Transition>
            <template v-if="isAll">
              <Button
                icon="pi pi-download"
                severity="secondary"
                size="small"
                aria-haspopup="true"
                :label="t('audit.export')"
                :loading="exporting"
                @click="exportMenu?.toggle($event)"></Button>
              <Menu ref="export-menu" :model="exportItems" popup>
                <template #start>
                  <p class="max-w-64 px-3 py-2 text-ink-muted text-xs">
                    {{ t("audit.exportHint") }}
                  </p>
                </template>
              </Menu>
            </template>
          </div>
          <div class="flex flex-wrap gap-2 items-center">
            <FilterSelect
              v-model="filters.category"
              :label="t('audit.category')"
              :options="categoryOptions"
              :placeholder="t('audit.anyCategory')" />
            <FilterSelect
              v-model="filters.action"
              :label="t('audit.action')"
              :options="actionOptions"
              :placeholder="t('audit.anyAction')" />
            <FilterSelect
              v-model="filters.risk"
              :label="t('audit.risk')"
              :options="riskOptions"
              :placeholder="t('audit.anyRisk')" />
            <FilterSelect
              v-model="filters.success"
              :label="t('audit.result')"
              :options="resultOptions"
              :placeholder="t('audit.anyResult')" />
            <FilterSelect
              v-if="isAll"
              v-model="filters.client"
              :label="t('audit.client')"
              :options="clientOptions"
              :placeholder="t('audit.anyClient')" />
            <InputText
              v-if="isAll"
              v-model.trim="filters.actor"
              class="filter-input"
              size="small"
              :aria-label="t('audit.actor')"
              :data-active="filters.actor !== '' || undefined"
              :placeholder="t('audit.actorPlaceholder')" />
            <InputText
              v-if="isAll"
              v-model.trim="filters.ip"
              class="filter-input"
              size="small"
              :aria-label="t('audit.ip')"
              :data-active="filters.ip !== '' || undefined"
              :placeholder="t('audit.ip')" />
            <IconField class="filter-input">
              <InputIcon class="pi pi-search" />
              <InputText
                v-model.trim="filters.keyword"
                class="w-full"
                size="small"
                :aria-label="t('audit.keyword')"
                :data-active="filters.keyword !== '' || undefined"
                :placeholder="t('audit.keyword')" />
            </IconField>
            <Transition name="fade">
              <Button
                v-if="hasFilters"
                icon="pi pi-filter-slash"
                severity="secondary"
                size="small"
                variant="text"
                :label="t('audit.clearFilters')"
                @click="clearFilters"></Button>
            </Transition>
          </div>
        </div>
      </template>
      <template #empty>
        <p class="py-8 text-center text-ink-muted text-sm">
          {{ t("audit.empty") }}
        </p>
      </template>

      <Column :sortable="isAll" sort-field="time" :header="t('audit.time')">
        <template #body="{ data }">
          <span
            class="block min-w-20 num sm:whitespace-nowrap text-ink text-sm">
            {{ fmtDateTime(data.time) }}
          </span>
        </template>
      </Column>
      <Column :header="t('audit.action')">
        <template #body="{ data }">
          <div class="flex flex-col gap-0.5 items-start">
            <button
              class="cell-link font-medium text-ink text-sm"
              type="button"
              :aria-label="
                t('audit.filterBy', { value: fmt.actionLabel(data.action) })
              "
              @click="filterAction(data)">
              {{ fmt.actionLabel(data.action) }}
            </button>
            <span class="text-ink-faint text-xs">
              {{ fmt.categoryLabel(data.category) }}
              <template v-if="attempts(data)"> · {{ attempts(data) }}</template>
            </span>
            <p class="lg:hidden text-ink-muted text-xs">
              {{ fmt.actorLabel(data) }}
              <template v-if="fmt.targetLabel(data)">
                → {{ fmt.targetLabel(data) }}</template
              >
            </p>
          </div>
        </template>
      </Column>
      <Column :header="t('audit.risk')">
        <template #body="{ data }">
          <div class="flex flex-col gap-1 items-start">
            <StatusPill
              :label="fmt.riskLabel(data.risk)"
              :tone="fmt.riskTone(data.risk)" />
            <StatusPill
              v-if="!data.success"
              dot
              tone="danger"
              :label="t('audit.failed')" />
          </div>
        </template>
      </Column>
      <Column
        :sortable="isAll"
        sort-field="actor"
        :header="t('audit.actor')"
        :pt="{
          headerCell: { class: 'hidden lg:table-cell' },
          bodyCell: { class: 'hidden lg:table-cell' }
        }">
        <template #body="{ data }">
          <button
            v-if="isAll && data.actor"
            class="cell-link text-ink text-sm whitespace-nowrap"
            type="button"
            :aria-label="t('audit.filterBy', { value: data.actor })"
            @click="filterActor(data)">
            {{ data.actor }}
          </button>
          <span v-else class="text-ink text-sm whitespace-nowrap">
            {{ fmt.actorLabel(data) }}
          </span>
          <p v-if="data.client" class="text-ink-faint text-xs">
            <i
              v-if="data.client === 'MCP'"
              class="mr-0.5 pi pi-sparkles text-[0.625rem]"
              aria-hidden="true"></i>
            {{ fmt.clientLabel(data.client) }}
            <template v-if="data.apiTokenName">
              · {{ data.apiTokenName }}</template
            >
          </p>
        </template>
      </Column>
      <Column
        :header="t('audit.target')"
        :pt="{
          headerCell: { class: 'hidden lg:table-cell' },
          bodyCell: { class: 'hidden lg:table-cell' }
        }">
        <template #body="{ data }">
          <template v-if="fmt.targetLabel(data)">
            <button
              class="block cell-link max-w-56 text-ink text-sm truncate"
              type="button"
              :aria-label="
                t('audit.filterBy', { value: fmt.targetLabel(data) ?? '' })
              "
              :title="data.targetId"
              @click="filterTarget(data)">
              {{ fmt.targetLabel(data) }}
            </button>
            <p class="text-ink-faint text-xs">
              {{ fmt.targetTypeLabel(data.targetType) }}
              <template v-if="data.subject"> · {{ data.subject }}</template>
            </p>
          </template>
          <span v-else class="text-ink-faint text-sm">—</span>
        </template>
      </Column>
      <Column
        :header="t('sessions.ip')"
        :pt="{
          headerCell: { class: 'hidden md:table-cell' },
          bodyCell: { class: 'hidden md:table-cell' }
        }">
        <template #body="{ data }">
          <button
            v-if="isAll && data.ip"
            class="cell-link font-code text-ink text-sm whitespace-nowrap"
            type="button"
            :aria-label="t('audit.filterBy', { value: data.ip })"
            @click="filterIp(data)">
            {{ data.ip }}
          </button>
          <span v-else class="font-code text-ink-muted text-sm">
            {{ data.ip ?? "—" }}
          </span>
        </template>
      </Column>
      <Column :pt="{ bodyCell: { class: 'w-0' } }">
        <template #body="{ data }">
          <div class="flex justify-end">
            <OperationButton
              icon="pi-info-circle"
              :label="t('audit.details')"
              @click="openDetails(data)" />
          </div>
        </template>
      </Column>
    </AsyncDataTable>

    <!-- Details -->
    <Drawer
      v-model:visible="drawer"
      class="audit-drawer"
      @after-hide="selected = null"
      position="right"
      :header="t('audit.details')"
      :pt="{ closeButton: { 'aria-label': t('audit.close') } }">
      <div v-if="selected" class="flex flex-col gap-5">
        <div class="flex flex-col gap-2">
          <p class="font-semibold text-base text-ink">
            {{ fmt.actionLabel(selected.action) }}
          </p>
          <div class="flex flex-wrap gap-1.5">
            <StatusPill
              :label="`${t('audit.risk')}: ${fmt.riskLabel(selected.risk)}`"
              :tone="fmt.riskTone(selected.risk)" />
            <StatusPill
              dot
              :label="selected.success ? t('audit.success') : t('audit.failed')"
              :tone="selected.success ? 'success' : 'danger'" />
          </div>
        </div>
        <dl class="divide-hairline divide-y">
          <div class="x-row">
            <dt>{{ t("audit.time") }}</dt>
            <dd class="num text-ink">{{ fmtDateTime(selected.time) }}</dd>
          </div>
          <div class="x-row">
            <dt>{{ t("audit.category") }}</dt>
            <dd class="text-ink">{{ fmt.categoryLabel(selected.category) }}</dd>
          </div>
          <div v-if="selected.message" class="x-row">
            <dt>{{ t("audit.message") }}</dt>
            <dd class="break-words text-ink">{{ selected.message }}</dd>
          </div>
          <div v-if="selected.code !== undefined" class="x-row">
            <dt>{{ t("audit.code") }}</dt>
            <dd class="num text-ink">{{ selected.code }}</dd>
          </div>
          <div class="x-row">
            <dt>{{ t("audit.actor") }}</dt>
            <dd class="text-ink">
              {{ fmt.actorLabel(selected) }}
              <span
                v-if="selected.actor && selected.actorRole"
                class="text-ink-faint text-xs">
                ({{ roleName(selected.actorRole) }})
              </span>
            </dd>
          </div>
          <div v-if="selected.client" class="x-row">
            <dt>{{ t("audit.client") }}</dt>
            <dd class="text-ink">
              {{ fmt.clientLabel(selected.client) }}
              <span
                v-if="selected.clientName"
                class="block break-words font-code text-ink-faint text-xs">
                {{ selected.clientName }}
              </span>
            </dd>
          </div>
          <div
            v-if="selected.apiTokenName || selected.apiTokenUuid"
            class="x-row">
            <dt>{{ t("audit.apiToken") }}</dt>
            <dd class="break-words text-ink">
              {{ selected.apiTokenName }}
              <span class="x-oid">{{ selected.apiTokenUuid }}</span>
            </dd>
          </div>
          <div v-if="selected.ip" class="x-row">
            <dt>{{ t("sessions.ip") }}</dt>
            <dd class="font-code text-ink">{{ selected.ip }}</dd>
          </div>
          <div v-if="selected.sessionId" class="x-row">
            <dt>{{ t("audit.session") }}</dt>
            <dd class="break-all font-code text-ink text-xs">
              {{ selected.sessionId }}
            </dd>
          </div>
          <div v-if="selected.userAgent" class="x-row">
            <dt>{{ t("audit.userAgent") }}</dt>
            <dd class="break-words text-ink text-xs">
              {{ selected.userAgent }}
            </dd>
          </div>
          <div v-if="selected.targetType" class="x-row">
            <dt>{{ t("audit.target") }}</dt>
            <dd class="break-words text-ink">
              {{ fmt.targetTypeLabel(selected.targetType) }}
              <template v-if="selected.targetName">
                · {{ selected.targetName }}</template
              >
              <span v-if="selected.targetId" class="x-oid">{{
                selected.targetId
              }}</span>
            </dd>
          </div>
          <div v-if="selected.subject" class="x-row">
            <dt>{{ t("audit.subject") }}</dt>
            <dd class="text-ink">{{ selected.subject }}</dd>
          </div>
        </dl>
        <section v-if="detailEntries.length > 0">
          <h3 class="x-heading">{{ t("audit.detail") }}</h3>
          <dl class="divide-hairline divide-y">
            <div v-for="d in detailEntries" :key="d.key" class="x-row">
              <dt class="font-code text-xs">{{ d.key }}</dt>
              <dd class="break-words text-ink text-sm">{{ d.value }}</dd>
            </div>
          </dl>
        </section>
      </div>
    </Drawer>
  </div>
</template>

<style scoped>
.filter-input {
  flex: 1 1 9rem;
  min-width: 9rem;
}
@media (width >= 40rem) {
  .filter-input {
    flex: 0 0 auto;
    width: 11rem;
  }
}
.filter-input[data-active],
.filter-input :deep([data-active]) {
  border-color: var(--accent);
}
.cell-link {
  border-radius: 4px;
  text-align: start;
  text-decoration: underline dotted transparent;
  text-underline-offset: 3px;
  transition: text-decoration-color var(--dur-fast) ease;
}
.cell-link:hover {
  text-decoration-color: currentColor;
  color: var(--accent);
}
.cell-link:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
</style>

<style>
.p-drawer.audit-drawer {
  margin: 0.75rem;
  height: calc(100dvh - 1.5rem);
  width: min(32rem, calc(100vw - 1.5rem));
  border-radius: var(--island-radius);
  background: var(--glass-bg-strong);
  border: 1px solid var(--glass-border);
  -webkit-backdrop-filter: blur(24px) saturate(170%);
  backdrop-filter: blur(24px) saturate(170%);
  box-shadow:
    inset 0 1px 0 var(--glass-highlight),
    0 30px 60px -24px var(--glass-shadow);
}
.p-drawer.audit-drawer .x-row {
  @media (width >= 40rem) {
    grid-template-columns: 8rem 1fr;
  }
}
</style>
