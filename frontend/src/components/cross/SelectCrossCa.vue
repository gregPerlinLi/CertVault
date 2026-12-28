<script setup lang="ts">
// CAs that can take part in cross-signing, including those of other admins
import type { CaRefDTO } from "@api/types";
import { getCrossCandidates } from "@api/admin/cert/cross";

/* Models */
const selection = defineModel<CaRefDTO | null>({ required: true });

// Properties
const { exclude } = defineProps<{
  inputId: string;
  /** The CA on the other side */
  exclude?: string;
}>();

/* Services */
const { t, fmtDate } = useI18n();
const { error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Reactive */
const search = ref("");
const loading = ref(false);
const found = ref<CaRefDTO[]>([]);

/* Computed */
const options = computed(() => {
  const list = found.value.filter((c) => c.uuid !== exclude);
  const s = selection.value;
  // Keep the chosen one while something else is searched
  return s && !list.some((c) => c.uuid === s.uuid) ? [s, ...list] : list;
});

/* Actions */
const refresh = async () => {
  loading.value = true;
  try {
    const page = await getCrossCandidates({
      keyword: search.value || undefined,
      limit: 50,
      abort: { signal: getSignal() }
    });
    if (isActive.value) {
      found.value = page.list ?? [];
    }
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("selectCa.failed"));
    }
  }
  loading.value = false;
};

watchDebounced(search, refresh, { debounce: 400 });
onMounted(refresh);
</script>

<template>
  <Select
    v-model="selection"
    class="w-full"
    data-key="uuid"
    option-label="comment"
    :input-id="inputId"
    :loading="loading"
    :options="options"
    :placeholder="t('selectCa.placeholder')"
    checkmark>
    <template #header>
      <div class="px-4 py-2">
        <IconField>
          <InputIcon class="pi pi-search" />
          <InputText
            v-model.trim="search"
            class="w-full"
            size="small"
            :aria-label="t('common.search')"
            :placeholder="t('common.search')" />
        </IconField>
      </div>
    </template>
    <template #option="{ option }">
      <span class="flex flex-col min-w-0 w-full">
        <span class="truncate">{{ option.comment }}</span>
        <span class="text-ink-faint text-xs truncate">
          {{ option.mine ? t("cross.mine") : option.owner }} ·
          {{ option.algorithm }} · {{ fmtDate(option.notAfter) }}
        </span>
      </span>
    </template>
  </Select>
</template>
