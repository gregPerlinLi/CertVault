<script setup lang="ts">
import type { CaInfoDTO } from "@api/types";
import { getAllCaInfo } from "@api/admin/cert/ca";
import { getAllBindedCaInfo } from "@api/user/cert/ca";

/* Models */
const selection = defineModel<CaInfoDTO | null>("selection");

// Properties
const props = defineProps<{
  invalid?: boolean;
  /** Greys out CAs that cannot issue sub-CAs */
  requireSubCa?: boolean;
  optionLabel?: string;
  showClear?: boolean;
  variant?: "binding";
  visible: boolean;
}>();

// Emits
defineEmits<{ focus: [] }>();

/* Services */
const { t } = useI18n();
const { error } = useNotify();
const { isActive, getSignal, reset, cancel } = useAsyncGuard();

/* Reactives */
const caList = reactive({
  first: 0,
  total: 0,
  search: "",
  data: [] as CaInfoDTO[],
  loading: false
});

/* Computed */
const fetchFn = computed(() =>
  props.variant === "binding" ? getAllCaInfo : getAllBindedCaInfo
);

/* Actions */
const refresh = async () => {
  caList.loading = true;
  try {
    selection.value = null;

    const data = await fetchFn.value({
      page: Math.floor(caList.first / 10) + 1,
      limit: 10,
      keyword: caList.search,
      orderBy: "status",
      isAsc: false,
      abort: { signal: getSignal() }
    });

    if (isActive.value) {
      caList.total = data.total;
      caList.data = data.list ?? [];
    }
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("selectCa.failed"));
    }
  }
  caList.loading = false;
};

/* Watches */
watch(
  () => props.visible,
  (newValue) => {
    if (newValue) {
      reset();
      refresh();
    } else {
      cancel();
      selection.value = null;
      caList.first = 0;
      caList.total = 0;
      caList.search = "";
      caList.data = [];
      caList.loading = false;
    }
  }
);
watch(
  () => caList.first,
  () => refresh()
);
watchDebounced(
  () => caList.search,
  () => refresh(),
  { debounce: 500, maxWait: 1000 }
);

usePageMotion({
  // The overlay is teleported to <body>, only one can be open at a time
  target: () => document.querySelector(".p-select-overlay"),
  first: () => caList.first,
  rows: () => 10,
  data: () => caList.data,
  loading: () => caList.loading,
  selector: ".p-select-option"
});

/* Hooks */
onBeforeMount(() => refresh());
</script>

<template>
  <Select
    v-model="selection"
    class="w-full"
    :placeholder="t('selectCa.placeholder')"
    :invalid="invalid"
    :option-label="optionLabel"
    :options="caList.data"
    :option-disabled="
      (ca: CaInfoDTO) => requireSubCa === true && !ca.allowSubCa
    "
    :pt="{
      virtualScroller: {
        root: { class: 'overflow-x-hidden! [&_.p-select-list]:w-full' }
      }
    }"
    :show-clear="showClear"
    :virtual-scroller-options="{
      itemSize: 52,
      lazy: true,
      loading: caList.loading,
      showLoader: true
    }"
    @focus="$emit('focus')"
    checkmark>
    <template #header>
      <div class="px-4 py-2">
        <IconField>
          <InputIcon class="pi pi-search" />
          <InputText
            v-model.trim="caList.search"
            class="w-full"
            size="small"
            :placeholder="t('common.search')" />
        </IconField>
      </div>
    </template>
    <template #value="{ value, placeholder }">
      <span v-if="value" class="flex gap-2 items-baseline min-w-0">
        <span class="text-ink truncate">{{ value.comment }}</span>
        <span class="font-code shrink-0 text-ink-faint text-xs">
          {{ value.algorithm }} · {{ value.uuid.slice(0, 8) }}
        </span>
      </span>
      <span v-else>{{ placeholder }}</span>
    </template>
    <template #option="{ option }">
      <span class="flex flex-col min-w-0 w-full">
        <span class="flex gap-2 items-center min-w-0">
          <span class="truncate">{{ option.comment }}</span>
          <i
            v-if="option.parentCa === null"
            class="pi pi-star-fill shrink-0 text-[0.6rem] text-accent"></i>
          <span
            v-if="requireSubCa && !option.allowSubCa"
            class="ml-auto no-sub shrink-0">
            {{ t("selectCa.noSubCa") }}
          </span>
        </span>
        <span class="font-code text-ink-faint text-[0.6875rem] truncate">
          {{ option.algorithm }} {{ option.keySize }} · {{ option.uuid }}
        </span>
      </span>
    </template>
    <template #footer>
      <Paginator
        v-model:first="caList.first"
        current-page-report-template="{currentPage}/{totalPages}"
        template="FirstPageLink PrevPageLink CurrentPageReport NextPageLink LastPageLink"
        :rows="10"
        :total-records="caList.total" />
    </template>
  </Select>
</template>

<style scoped>
.no-sub {
  padding: 0.0625rem 0.5rem;
  border-radius: 999px;
  font-size: 0.6875rem;
  color: var(--ink-muted);
  background: var(--well);
  border: 1px solid var(--hairline);
}
</style>
