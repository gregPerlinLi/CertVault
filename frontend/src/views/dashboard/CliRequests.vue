<script setup lang="ts">
// Private key exports the CLI asked for: those waiting for an answer, and the last 30 days
import type { ComponentPublicInstance } from "vue";
import type { CliRequestDTO } from "@api/types";
import { getCliRequest, getCliRequests } from "@api/user/cli";
import { cliRequestTone } from "@utils/cli-request";
import CliRequestDlg from "@comps/dialog/cert/CliRequestDlg.vue";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("history-table");

/* Services */
const route = useRoute();
const router = useRouter();
const { t, fmtDateTime } = useI18n();
const { error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();
const { refresh: refreshCount } = useCliRequests();
const { refresh: refreshMessages } = useMessages();

/* Reactive */
const pending = ref<CliRequestDTO[] | null>(null);
const table = reactive({
  data: [] as CliRequestDTO[],
  total: 0,
  first: 0,
  rows: 10,
  loading: false
});
const selected = ref<CliRequestDTO>();
const dialog = ref(false);

usePageMotion({
  target: () => refTable.value?.$el,
  first: () => table.first,
  rows: () => table.rows,
  data: () => table.data,
  loading: () => table.loading
});

/* Helpers */
const names = (r: CliRequestDTO) =>
  r.certificates.map((c) => c.comment || c.uuid).join(t("tokens.listSep"));

/* Actions */
/** quiet: the regular check, which neither shows a spinner nor reports errors */
const loadPending = async (quiet = false) => {
  try {
    const page = await getCliRequests({
      open: true,
      page: 1,
      limit: 100,
      abort: { signal: getSignal() }
    });
    const known = pending.value?.length ?? 0;
    pending.value = page.list ?? [];
    // One was answered elsewhere or expired: it is in the history now
    if (quiet && pending.value.length < known) {
      void loadHistory();
    }
  } catch (err: unknown) {
    if (isActive.value && !quiet) {
      pending.value ??= [];
      error((err as Error).message, t("cli.loadFailed"));
    }
  }
};
const loadHistory = async () => {
  table.loading = true;
  try {
    const page = await getCliRequests({
      open: false,
      page: Math.floor(table.first / table.rows) + 1,
      limit: table.rows,
      abort: { signal: getSignal() }
    });
    table.total = page.total;
    table.data = page.list ?? [];
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("cli.loadFailed"));
    }
  }
  table.loading = false;
};
const refresh = () =>
  Promise.all([
    loadPending(),
    loadHistory(),
    refreshCount(),
    refreshMessages()
  ]);
const open = (r: CliRequestDTO) => {
  selected.value = r;
  dialog.value = true;
};

/* Watches */
watch(() => [table.first, table.rows], loadHistory);
/** The link the CLI shows opens the dialog */
watch(
  () => route.query.request,
  async (uuid) => {
    if (typeof uuid !== "string" || !uuid) {
      return;
    }
    try {
      open(await getCliRequest({ uuid, abort: { signal: getSignal() } }));
    } catch (err: unknown) {
      if (isActive.value) {
        error((err as Error).message, t("cli.notFound"));
      }
    }
    if (isActive.value) {
      // Not again after a reload
      void router.replace({ query: {} });
    }
  },
  { immediate: true }
);
useIntervalFn(() => {
  if (!document.hidden) {
    void loadPending(true);
  }
}, 4000);
onMounted(() => {
  void loadPending();
  void loadHistory();
});
</script>

<template>
  <div class="flex flex-col gap-4">
    <Island
      class="rise"
      :description="t('cli.intro')"
      :title="t('cli.pending')">
      <template #actions>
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
      </template>
      <Transition mode="out-in" name="fade">
        <div
          v-if="pending === null"
          key="loading"
          class="flex flex-col gap-2"
          role="status"
          :aria-label="t('cli.loading')">
          <Skeleton height="4rem" />
        </div>
        <p
          v-else-if="pending.length === 0"
          key="empty"
          class="flex flex-col gap-2 items-center py-6 text-center text-ink-muted text-sm">
          <i
            class="pi pi-check-circle text-success text-xl"
            aria-hidden="true"></i>
          {{ t("cli.nonePending") }}
        </p>
        <TransitionGroup
          v-else
          key="list"
          class="flex flex-col gap-2"
          name="list"
          tag="ul"
          aria-live="polite">
          <li
            v-for="r in pending"
            :key="r.uuid"
            class="flex flex-wrap gap-3 items-center px-4 py-3 well">
            <code class="font-code font-semibold shrink-0 text-ink">{{
              r.code
            }}</code>
            <div class="flex-1 min-w-48">
              <p class="font-medium text-ink text-sm break-words">
                {{ names(r) }}
              </p>
              <p class="text-ink-muted text-xs">
                {{ r.hostName ?? t("common.unknown") }} ·
                <span class="num">{{ fmtDateTime(r.createdAt) }}</span>
              </p>
            </div>
            <Button
              size="small"
              :label="t('cli.review')"
              @click="open(r)"></Button>
          </li>
        </TransitionGroup>
      </Transition>
    </Island>

    <Island
      class="rise"
      style="--i: 1"
      :description="t('cli.historyDesc')"
      :padded="false"
      :title="t('cli.history')">
      <AsyncDataTable
        ref="history-table"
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
        <template #empty>
          <p class="py-8 text-center text-ink-muted text-sm">
            {{ t("cli.empty") }}
          </p>
        </template>
        <Column :header="t('cli.colCertificates')">
          <template #body="{ data }">
            <p class="font-medium max-w-80 text-ink truncate">
              {{ names(data) }}
            </p>
            <p class="font-code text-[0.6875rem] text-ink-faint">
              {{ data.code }}
            </p>
            <div class="md:hidden mt-1.5">
              <StatusPill
                dot
                :label="t(`cli.status.${(data as CliRequestDTO).status}`)"
                :tone="cliRequestTone(data.status)" />
            </div>
          </template>
        </Column>
        <Column
          :header="t('cli.host')"
          :pt="{
            headerCell: { class: 'hidden md:table-cell' },
            bodyCell: { class: 'hidden md:table-cell' }
          }">
          <template #body="{ data }">
            <p class="max-w-56 text-ink text-sm truncate">
              {{ data.hostName ?? t("common.unknown") }}
            </p>
            <p class="font-code text-ink-faint text-xs">{{ data.requestIp }}</p>
          </template>
        </Column>
        <Column
          :header="t('cli.createdAt')"
          :pt="{
            headerCell: { class: 'hidden lg:table-cell' },
            bodyCell: { class: 'hidden lg:table-cell' }
          }">
          <template #body="{ data }">
            <span class="num text-ink-muted text-sm whitespace-nowrap">{{
              fmtDateTime(data.createdAt)
            }}</span>
          </template>
        </Column>
        <Column
          :header="t('cli.statusLabel')"
          :pt="{
            headerCell: { class: 'hidden md:table-cell' },
            bodyCell: { class: 'hidden md:table-cell' }
          }">
          <template #body="{ data }">
            <StatusPill
              dot
              :label="t(`cli.status.${(data as CliRequestDTO).status}`)"
              :tone="cliRequestTone(data.status)" />
          </template>
        </Column>
        <Column :pt="{ bodyCell: { class: 'w-0' } }">
          <template #body="{ data }">
            <OperationButton
              icon="pi-info-circle"
              :label="t('cli.details')"
              @click="open(data)" />
          </template>
        </Column>
      </AsyncDataTable>
    </Island>
  </div>

  <CliRequestDlg
    v-model:visible="dialog"
    :request="selected"
    @decided="refresh" />
</template>
