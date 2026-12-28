<script setup lang="ts">
// The CAs whose users can be managed, always in view
import type { CaInfoDTO } from "@api/types";
import { getAllCaInfo } from "@api/admin/cert/ca";
import { certPhase } from "@utils/cert";

const ROWS = 10;

// Properties
const { selected } = defineProps<{ selected?: string }>();

// Emits
const emit = defineEmits<{
  pick: [ca: CaInfoDTO];
  loaded: [cas: CaInfoDTO[]];
}>();

/* Services */
const { t } = useI18n();
const { error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Stores */
const { username } = useUserStore();

/* Reactive */
const refList = useTemplateRef<HTMLElement>("list");
const cas = ref<CaInfoDTO[]>([]);
const total = ref(0);
const first = ref(0);
const search = ref("");
const loading = ref(true);
const ready = ref(false);

/* Actions */
let run = 0;
const refresh = async () => {
  const id = ++run;
  loading.value = true;
  try {
    const page = await getAllCaInfo({
      page: first.value / ROWS + 1,
      limit: ROWS,
      keyword: search.value || undefined,
      orderBy: "status",
      isAsc: false,
      abort: { signal: getSignal() }
    });
    if (id === run && isActive.value) {
      cas.value = page.list ?? [];
      total.value = page.total;
      ready.value = true;
      emit("loaded", cas.value);
    }
  } catch (err: unknown) {
    if (id === run && isActive.value) {
      error((err as Error).message, t("selectCa.failed"));
    }
  }
  if (id === run) {
    loading.value = false;
  }
};
/** Why nobody can issue from it right now */
const problem = (ca: CaInfoDTO) =>
  ca.revokedAt
    ? t("binding.state.revoked")
    : certPhase(ca) === "expired"
      ? t("binding.state.expired")
      : !ca.available
        ? t("binding.state.disabled")
        : null;

/* Watches */
watch(first, refresh);
watchDebounced(
  search,
  () => (first.value === 0 ? refresh() : (first.value = 0)),
  { debounce: 300 }
);
usePageMotion({
  target: () => refList.value,
  first: () => first.value,
  rows: () => ROWS,
  data: () => cas.value,
  loading: () => loading.value,
  selector: ".ca-row"
});

/* Hooks */
onMounted(refresh);
</script>

<template>
  <section class="flex flex-col gap-3 glass p-4">
    <IconField>
      <InputIcon class="pi pi-search" />
      <InputText
        v-model.trim="search"
        class="w-full"
        size="small"
        :aria-label="t('binding.searchCa')"
        :placeholder="t('binding.searchCa')" />
    </IconField>
    <div v-if="!ready && loading" class="flex flex-col gap-2">
      <Skeleton v-for="i in 5" :key="i" border-radius="14px" height="3.5rem" />
    </div>
    <div v-else-if="!ready">
      <Button
        icon="pi pi-refresh"
        severity="secondary"
        size="small"
        variant="outlined"
        :label="t('common.retry')"
        @click="refresh"></Button>
    </div>
    <p
      v-else-if="cas.length === 0"
      class="py-8 reveal text-center text-ink-muted text-sm">
      {{ search ? t("binding.noCaMatch") : t("binding.noCa") }}
    </p>
    <ul
      v-else
      ref="list"
      class="ca-list"
      :aria-busy="loading"
      :aria-label="t('binding.caLabel')">
      <li v-for="ca in cas" :key="ca.uuid">
        <button
          class="ca-row"
          type="button"
          :aria-current="ca.uuid === selected || undefined"
          @click="emit('pick', ca)">
          <i class="ca-icon pi pi-building-columns" aria-hidden="true"></i>
          <span class="flex flex-1 flex-col min-w-0">
            <span
              class="break-words font-medium leading-snug line-clamp-2 text-ink text-sm"
              :title="ca.comment"
              >{{ ca.comment }}</span
            >
            <span class="text-ink-faint text-xs truncate">
              {{
                ca.parentCa === null
                  ? t("binding.root")
                  : t("binding.intermediate")
              }}
              · {{ ca.algorithm }}
              <template v-if="ca.owner !== username">
                · {{ ca.owner }}
              </template>
            </span>
          </span>
          <StatusPill v-if="problem(ca)" tone="muted" :label="problem(ca)!" />
          <span class="lg:hidden" aria-hidden="true">
            <i class="pi pi-chevron-right text-ink-faint text-xs"></i>
          </span>
        </button>
      </li>
    </ul>
    <Paginator
      v-if="total > ROWS"
      v-model:first="first"
      current-page-report-template="{currentPage} / {totalPages}"
      template="PrevPageLink CurrentPageReport NextPageLink"
      :rows="ROWS"
      :total-records="total" />
  </section>
</template>

<style scoped>
.ca-list {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  transition: opacity var(--dur-fast) ease;
}
.ca-list[aria-busy="true"] {
  opacity: 0.6;
}
.ca-row {
  display: flex;
  gap: 0.75rem;
  align-items: center;
  width: 100%;
  min-height: 3.5rem;
  padding: 0.5rem 0.75rem;
  border: 1px solid transparent;
  border-radius: 14px;
  text-align: left;
  cursor: pointer;
  transition:
    background-color var(--dur) var(--ease-out),
    border-color var(--dur) var(--ease-out);
}
.ca-row:hover {
  background: var(--well);
}
.ca-row:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}
.ca-row[aria-current] {
  border-color: color-mix(in srgb, var(--accent) 45%, transparent);
  background: var(--accent-soft);
}
.ca-icon {
  color: var(--ink-faint);
  transition: color var(--dur) var(--ease-out);
}
.ca-row[aria-current] .ca-icon {
  color: var(--accent);
}
</style>
