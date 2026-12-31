<script setup lang="ts">
import type { ComponentPublicInstance } from "vue";
import type {
  AbortOption,
  PageVO,
  UserProfileDTO,
  UsrFilterParams,
  UsrOrderBy
} from "@api/types";
import type { DataTableCellEditCompleteEvent } from "primevue/datatable";

/* Async components */
const AsyncDataTable = useAsyncDataTable();
const refTable = useTemplateRef<ComponentPublicInstance>("table");

/* Models */
const first = defineModel<number>("first", { default: 0 });
const totalRecords = defineModel<number>("total-records", { default: 0 });
const rows = defineModel<number>("rows", { default: 10 });
const search = defineModel<string>("search", { default: "" });
const data = defineModel<UserProfileDTO[]>("data", { default: () => [] });
const selection = defineModel<UserProfileDTO[]>("selection", {
  default: () => []
});
const loading = defineModel<boolean>("loading", { default: false });

// Properties
const props = defineProps<{
  editable?: boolean;
  refreshFn: (
    params: {
      page: number;
      limit: number;
      keyword?: string;
      orderBy: UsrOrderBy;
      isAsc: boolean;
      abort?: AbortOption;
    } & UsrFilterParams
  ) => PageVO<UserProfileDTO> | Promise<PageVO<UserProfileDTO>>;
  selectable?: boolean;
}>();

// Emits
defineEmits<{
  cellEditComplete: [DataTableCellEditCompleteEvent];
}>();

/* Services */
const { t, fmtNumber } = useI18n();
const { error } = useNotify();
const { roleName } = useUserStore();
const { isActive, getSignal, reset, cancel } = useAsyncGuard();

/* Reactive */
const role = ref<NonNullable<UsrFilterParams["role"]> | null>(null);
const { sortField, sortOrder, sortParams } = useTableSort<UsrOrderBy>({
  orderBy: "role",
  isAsc: false
});

/* Computed */
const roleOptions = computed(() =>
  ([3, 2, 1] as const).map((value) => ({
    value,
    label: roleName(value) ?? String(value)
  }))
);

/* Actions */
const resetStates = () => {
  first.value = 0;
  totalRecords.value = 0;
  rows.value = 10;
  search.value = "";
  role.value = null;
  sortField.value = undefined;
  sortOrder.value = undefined;
  data.value = [];
  selection.value = [];
  loading.value = false;
};
const refresh = async () => {
  if (!isActive.value) {
    return;
  }

  loading.value = true;
  selection.value = [];
  try {
    const page = await props.refreshFn({
      page: Math.floor(first.value / rows.value) + 1,
      limit: rows.value,
      keyword: search.value || undefined,
      role: role.value ?? undefined,
      ...sortParams.value,
      abort: { signal: getSignal() }
    });

    if (isActive.value) {
      totalRecords.value = page.total;
      data.value = page.list ?? [];
    }
  } catch (err: unknown) {
    if (isActive.value) {
      error((err as Error).message, t("users.fetchFailed"));
    }
  }
  loading.value = false;
};

/* Watches */
const toFirstPage = () => (first.value === 0 ? refresh() : (first.value = 0));
watch([first, rows], () => refresh());
watch([sortParams, role], toFirstPage);
watchDebounced(search, toFirstPage, { debounce: 500 });
usePageMotion({
  target: () => refTable.value?.$el,
  first: () => first.value,
  rows: () => rows.value,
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
    v-model:first="first"
    ref="table"
    v-model:rows="rows"
    v-model:selection="selection"
    v-model:sort-field="sortField"
    v-model:sort-order="sortOrder"
    data-key="username"
    :edit-mode="editable ? 'cell' : undefined"
    :loading="loading"
    :row-class="() => 'group'"
    :row-hover="data.length > 0"
    :rows-per-page-options="[10, 20, 50]"
    :total-records="totalRecords"
    :value="data"
    @cell-edit-complete="$emit('cellEditComplete', $event)"
    lazy
    paginator
    removable-sort
    scrollable>
    <!-- Header -->
    <template #header>
      <div class="flex flex-wrap gap-3 items-center">
        <p class="mr-auto text-ink-muted text-sm">
          <Transition mode="out-in" name="swap">
            <span :key="totalRecords">{{
              t("users.total", { n: fmtNumber(totalRecords) })
            }}</span>
          </Transition>
          <Transition name="fade">
            <span
              v-if="selection.length > 0"
              class="font-semibold ml-2 text-accent">
              ·
              <Transition mode="out-in" name="swap">
                <span :key="selection.length">{{
                  t("common.selected", { n: selection.length })
                }}</span>
              </Transition>
            </span>
          </Transition>
        </p>
        <slot name="actions"></slot>
        <FilterSelect
          v-model="role"
          :label="t('filter.role')"
          :options="roleOptions"
          :placeholder="t('filter.anyRole')" />
        <IconField class="w-full sm:w-60">
          <InputIcon class="pi pi-search" />
          <InputText
            v-model.trim="search"
            class="w-full"
            size="small"
            :aria-label="t('common.search')"
            :placeholder="t('users.searchPlaceholder')" />
        </IconField>
      </div>
      <p v-if="editable" class="mt-1.5 text-ink-faint text-xs">
        {{ t("users.editHint") }}
      </p>
    </template>

    <template #empty>
      <p class="py-10 text-center text-ink-muted text-sm">
        {{ t("users.empty") }}
      </p>
    </template>

    <!-- Selector -->
    <Column
      v-if="selectable ?? false"
      class="w-4"
      selection-mode="multiple"></Column>

    <!-- Info columns -->
    <Column sort-field="username" :header="t('users.col.username')" sortable>
      <template #body="{ data }: { data: UserProfileDTO }">
        <div class="flex gap-2.5 items-center md:min-w-40">
          <span class="avatar" :data-role="data.role" aria-hidden="true">
            {{ (data.displayName || data.username).slice(0, 1).toUpperCase() }}
          </span>
          <div class="min-w-0">
            <div class="flex gap-2 items-center">
              <p
                class="font-code max-w-52 text-sm truncate"
                :class="
                  data.role === 3
                    ? 'role-3'
                    : data.role === 2
                      ? 'role-2'
                      : 'text-ink'
                "
                :title="data.username">
                {{ data.username }}
              </p>
              <span class="md:hidden">
                <StatusPill
                  :label="roleName(data.role) ?? ''"
                  :tone="
                    data.role === 3
                      ? 'danger'
                      : data.role === 2
                        ? 'accent'
                        : 'muted'
                  " />
              </span>
            </div>
            <p class="max-w-44 md:hidden text-ink-muted text-xs truncate">
              {{ data.displayName }} · {{ data.email }}
            </p>
          </div>
        </div>
      </template>
    </Column>
    <Column
      field="displayName"
      sort-field="displayName"
      :header="t('users.col.displayName')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }: { data: UserProfileDTO }">
        <div class="flex gap-2 items-center min-w-36">
          <p class="max-w-56 text-ink truncate" :title="data.displayName">
            {{ data.displayName }}
          </p>
          <i
            v-if="editable ?? false"
            class="edit-hint pi pi-pencil text-ink-faint text-xs"></i>
        </div>
      </template>
      <template #editor="{ data }: { data: UserProfileDTO }">
        <InputText
          v-model="data.displayName"
          size="small"
          :aria-label="t('users.col.displayName')"
          autofocus />
      </template>
    </Column>
    <Column
      field="email"
      sort-field="email"
      :header="t('users.col.email')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }: { data: UserProfileDTO }">
        <div class="flex gap-2 items-center min-w-48">
          <p
            class="max-w-72 text-ink-muted text-sm truncate"
            :title="data.email">
            {{ data.email }}
          </p>
          <StatusPill
            v-if="data.emailConfirmed === false"
            class="shrink-0"
            tone="warn"
            :label="t('users.emailUnconfirmed')" />
          <i
            v-if="editable ?? false"
            class="edit-hint pi pi-pencil text-ink-faint text-xs"></i>
        </div>
      </template>
      <template #editor="{ data }: { data: UserProfileDTO }">
        <InputText
          v-model="data.email"
          size="small"
          :aria-label="t('users.col.email')"
          autofocus />
      </template>
    </Column>
    <Column
      sort-field="role"
      :header="t('users.col.role')"
      sortable
      :pt="{
        headerCell: { class: 'hidden md:table-cell' },
        bodyCell: { class: 'hidden md:table-cell' }
      }">
      <template #body="{ data }: { data: UserProfileDTO }">
        <StatusPill
          :label="roleName(data.role) ?? ''"
          :tone="
            data.role === 3 ? 'danger' : data.role === 2 ? 'accent' : 'muted'
          " />
        <p
          v-if="data.role > data.ownRole"
          class="mt-0.5 text-ink-faint text-xs whitespace-nowrap">
          {{ t("users.throughGroup", { role: roleName(data.ownRole) }) }}
        </p>
        <p
          v-if="data.groups?.length"
          class="max-w-52 mt-0.5 text-ink-faint text-xs truncate"
          :title="data.groups.join(t('tokens.listSep'))">
          {{ data.groups.join(t("tokens.listSep")) }}
        </p>
      </template>
    </Column>

    <!-- Operations column -->
    <slot name="operations"></slot>
  </AsyncDataTable>
</template>

<style scoped>
.avatar {
  display: grid;
  place-items: center;
  flex-shrink: 0;
  width: 1.75rem;
  height: 1.75rem;
  border-radius: 999px;
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--ink-muted);
  background: var(--well);
  border: 1px solid var(--hairline);
}
.avatar[data-role="2"] {
  color: var(--role-admin);
  background: var(--accent-soft);
}
.avatar[data-role="3"] {
  color: var(--role-superadmin);
  background: var(--danger-soft);
}
.edit-hint {
  opacity: 0;
  transition: opacity var(--dur-fast) ease;
}
:deep(tr:hover) .edit-hint {
  opacity: 1;
}
</style>
