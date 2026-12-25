<script setup lang="ts">
// Who may use one CA. A changed row stays where it is, so a slip is undone with the same button.
import type { CaInfoDTO, UserProfileDTO, UsrFilterParams } from "@api/types";
import {
  bindCaToUsrs,
  getAllCaBindedUsrs,
  getAllCaNotBindedUsrs,
  unbindCaFromUsrs
} from "@api/admin/cert/binding";
import { certPhase } from "@utils/cert";
import { useConfirm } from "primevue/useconfirm";

type Tab = "bound" | "unbound";

// Properties
const { ca } = defineProps<{ ca: CaInfoDTO }>();

// Emits
defineEmits<{ back: []; info: [] }>();

/* Services */
const confirm = useConfirm();
const { t, fmtNumber } = useI18n();
const { success, error } = useNotify();
const { isActive, getSignal } = useAsyncGuard();

/* Stores */
const { roleName } = useUserStore();

/* Reactive */
const refList = useTemplateRef<HTMLElement>("list");
const tab = ref<Tab>("bound");
const search = ref("");
const role = ref<NonNullable<UsrFilterParams["role"]> | null>(null);
const first = ref(0);
const rows = ref(10);
const users = ref<UserProfileDTO[]>([]);
/** Matching the search and role */
const counts = reactive<Record<Tab, number>>({ bound: 0, unbound: 0 });
const loading = ref(true);
const ready = ref(false);
/** Usernames, kept over pages */
const selected = ref(new Set<string>());
/** Moved to the other side since the list was loaded */
const moved = ref(new Set<string>());
const pending = ref(new Set<string>());
const bulkBusy = ref(false);
const announcement = ref("");

/* Computed */
const other = computed<Tab>(() =>
  tab.value === "bound" ? "unbound" : "bound"
);
const tabs = computed(() =>
  (["bound", "unbound"] as const).map((value) => ({
    value,
    label:
      `${t(`binding.${value}`)} ${ready.value ? fmtNumber(counts[value]) : ""}`.trim()
  }))
);
const roleOptions = computed(() =>
  ([3, 2, 1] as const).map((value) => ({
    value,
    label: roleName(value) ?? String(value)
  }))
);
const filtered = computed(() => search.value !== "" || role.value !== null);
const selectable = computed(() =>
  users.value.filter((u) => !moved.value.has(u.username))
);
const pageSelected = computed(
  () =>
    selectable.value.length > 0 &&
    selectable.value.every((u) => selected.value.has(u.username))
);
const someSelected = computed(
  () =>
    !pageSelected.value &&
    selectable.value.some((u) => selected.value.has(u.username))
);
const unusable = computed(
  () => !ca.available || !!ca.revokedAt || certPhase(ca) === "expired"
);

/* Actions */
const isBound = (u: UserProfileDTO) =>
  (tab.value === "bound") !== moved.value.has(u.username);

let run = 0;
const refresh = async () => {
  const id = ++run;
  loading.value = true;
  const filter = {
    uuid: ca.uuid,
    keyword: search.value || undefined,
    role: role.value ?? undefined,
    orderBy: "username" as const,
    isAsc: true,
    abort: { signal: getSignal() }
  };
  const fetchers = {
    bound: getAllCaBindedUsrs,
    unbound: getAllCaNotBindedUsrs
  };
  try {
    const [page, rest] = await Promise.all([
      fetchers[tab.value]({
        ...filter,
        page: Math.floor(first.value / rows.value) + 1,
        limit: rows.value
      }),
      fetchers[other.value]({ ...filter, page: 1, limit: 1 })
    ]);
    if (id !== run || !isActive.value) {
      return;
    }
    counts[tab.value] = page.total;
    counts[other.value] = rest.total;
    moved.value = new Set();
    if (first.value > 0 && first.value >= page.total) {
      // The last page became empty
      first.value =
        Math.max(0, Math.ceil(page.total / rows.value) - 1) * rows.value;
      return;
    }
    users.value = page.list ?? [];
    ready.value = true;
  } catch (err: unknown) {
    if (id === run && isActive.value) {
      error((err as Error).message, t("users.fetchFailed"));
    }
  }
  if (id === run) {
    loading.value = false;
  }
};
const toFirstPage = () => (first.value === 0 ? refresh() : (first.value = 0));

const change = async (usernames: string[], bind: boolean) => {
  await (bind ? bindCaToUsrs : unbindCaFromUsrs)({
    caUuid: ca.uuid,
    usernames,
    abort: { timeout: 30000 }
  });
  counts.bound += bind ? usernames.length : -usernames.length;
  counts.unbound += bind ? -usernames.length : usernames.length;
  // Away from this tab, or back to it
  const away = bind === (tab.value === "unbound");
  usernames.forEach((u) => {
    if (away) {
      moved.value.add(u);
    } else {
      moved.value.delete(u);
    }
    selected.value.delete(u);
  });
};
const toggle = async (u: UserProfileDTO) => {
  const bind = !isBound(u);
  pending.value.add(u.username);
  try {
    await change([u.username], bind);
    announcement.value = t(bind ? "binding.nowBound" : "binding.nowUnbound", {
      name: u.displayName || u.username
    });
  } catch (err: unknown) {
    error(
      (err as Error).message,
      t(bind ? "binding.bindFailed" : "binding.unbindFailed")
    );
    refresh();
  }
  pending.value.delete(u.username);
};
const runBulk = async () => {
  const bind = tab.value === "unbound";
  const usernames = [...selected.value];
  bulkBusy.value = true;
  try {
    await change(usernames, bind);
    success(
      t(bind ? "binding.bindDone" : "binding.unbindDone", {
        n: usernames.length
      })
    );
  } catch (err: unknown) {
    error(
      (err as Error).message,
      t(bind ? "binding.bindFailed" : "binding.unbindFailed")
    );
  }
  bulkBusy.value = false;
  refresh();
};
const bulk = () => {
  if (tab.value === "unbound") {
    return runBulk();
  }
  confirm.require({
    header: t("binding.unbindHeader"),
    message: t("binding.unbindMessage", {
      n: selected.value.size,
      ca: ca.comment
    }),
    icon: "pi pi-link",
    modal: true,
    acceptProps: { severity: "danger", label: t("binding.unbind") },
    rejectProps: { severity: "secondary" },
    accept: runBulk
  });
};
const select = (u: UserProfileDTO, on: boolean) =>
  on ? selected.value.add(u.username) : selected.value.delete(u.username);
const selectPage = (on: boolean) =>
  selectable.value.forEach((u) => select(u, on));
const clearFilters = () => {
  search.value = "";
  role.value = null;
};

/* Watches */
watch(first, async (now, before) => {
  if (now > before && moved.value.size > 0) {
    // Those behind moved up: this page, loaded again, continues without skipping anyone
    moved.value = new Set();
    await nextTick();
    first.value = before;
    return;
  }
  refresh();
});
watch(rows, toFirstPage);
watch(tab, () => {
  selected.value = new Set();
  toFirstPage();
});
watch(role, toFirstPage);
watchDebounced(search, toFirstPage, { debounce: 300 });
usePageMotion({
  target: () => refList.value,
  first: () => first.value,
  rows: () => rows.value,
  data: () => users.value,
  loading: () => loading.value,
  selector: ".usr-row"
});

/* Hooks */
onMounted(refresh);
</script>

<template>
  <section class="flex flex-col glass min-w-0 overflow-hidden">
    <header class="flex gap-3 items-start p-5 pb-4">
      <Button
        class="-ml-2 lg:hidden shrink-0"
        icon="pi pi-arrow-left"
        severity="secondary"
        variant="text"
        rounded
        :aria-label="t('binding.back')"
        @click="$emit('back')"></Button>
      <div class="flex-1 min-w-0">
        <h2 class="break-words font-semibold text-ink text-lg tracking-tight">
          {{ ca.comment }}
        </h2>
        <p class="hidden sm:block text-ink-muted text-sm">
          {{ t("binding.hint") }}
        </p>
      </div>
      <Button
        class="shrink-0"
        icon="pi pi-info-circle"
        severity="secondary"
        size="small"
        variant="outlined"
        :label="t('binding.caInfo')"
        @click="$emit('info')"></Button>
    </header>
    <p class="pb-4 px-5 sm:hidden text-ink-muted text-sm">
      {{ t("binding.hint") }}
    </p>
    <p
      v-if="unusable"
      class="flex gap-2 items-start pb-4 px-5 text-ink-muted text-sm">
      <i class="mt-1 pi pi-info-circle" aria-hidden="true"></i>
      {{ t("binding.unusable") }}
    </p>

    <div class="flex flex-wrap gap-3 items-center px-5 pb-4">
      <SlideSelect
        v-model="tab"
        class="mr-auto"
        option-label="label"
        option-value="value"
        size="small"
        :allow-empty="false"
        :aria-label="t('binding.show')"
        :disabled="bulkBusy"
        :options="tabs" />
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
          :aria-label="t('users.searchPlaceholder')"
          :placeholder="t('users.searchPlaceholder')" />
      </IconField>
    </div>

    <div v-if="!ready && loading" class="flex flex-col gap-2 pb-5 px-5">
      <Skeleton v-for="i in 6" :key="i" border-radius="12px" height="3.25rem" />
    </div>
    <div v-else-if="!ready" class="pb-5 px-5">
      <Button
        icon="pi pi-refresh"
        severity="secondary"
        size="small"
        variant="outlined"
        :label="t('common.retry')"
        @click="refresh"></Button>
    </div>

    <div
      v-else-if="users.length === 0"
      class="border-hairline border-t flex flex-col gap-3 items-center px-6 py-14 reveal text-center">
      <p class="text-ink-muted text-sm">
        {{ filtered ? t(`binding.noMatch.${tab}`) : t(`binding.none.${tab}`) }}
      </p>
      <Button
        v-if="counts[other] > 0"
        size="small"
        :label="
          tab === 'bound'
            ? t('binding.seeUnbound', { n: fmtNumber(counts.unbound) })
            : t('binding.seeBound', { n: fmtNumber(counts.bound) })
        "
        @click="tab = other"></Button>
      <Button
        v-else-if="filtered"
        severity="secondary"
        size="small"
        variant="outlined"
        :label="t('binding.clearFilters')"
        @click="clearFilters"></Button>
    </div>

    <template v-else>
      <!-- Select the page, act on the selection -->
      <div class="bulk" :data-active="selected.size > 0 || undefined">
        <Checkbox
          binary
          input-id="binding-select-page"
          :disabled="selectable.length === 0 || bulkBusy"
          :indeterminate="someSelected"
          :model-value="pageSelected"
          @update:model-value="selectPage(!pageSelected)" />
        <label class="mr-auto text-sm" for="binding-select-page">
          <Transition mode="out-in" name="swap">
            <span :key="selected.size">{{
              selected.size > 0
                ? t("common.selected", { n: selected.size })
                : t("binding.selectPage")
            }}</span>
          </Transition>
        </label>
        <Transition name="fade">
          <div v-if="selected.size > 0" class="flex gap-1">
            <Button
              severity="secondary"
              size="small"
              variant="text"
              :disabled="bulkBusy"
              :label="t('binding.clear')"
              @click="selected = new Set()"></Button>
            <Button
              size="small"
              :icon="tab === 'bound' ? 'pi pi-times' : 'pi pi-link'"
              :label="tab === 'bound' ? t('binding.unbind') : t('binding.bind')"
              :loading="bulkBusy"
              :severity="tab === 'bound' ? 'danger' : undefined"
              :variant="tab === 'bound' ? 'text' : undefined"
              @click="bulk"></Button>
          </div>
        </Transition>
      </div>

      <ul ref="list" class="usr-list" :aria-busy="loading">
        <li
          v-for="u in users"
          :key="u.username"
          class="usr-row"
          :data-selected="selected.has(u.username) || undefined">
          <Checkbox
            binary
            :disabled="moved.has(u.username) || bulkBusy"
            :input-id="`binding-user-${u.username}`"
            :model-value="selected.has(u.username)"
            @update:model-value="(on: boolean) => select(u, on)" />
          <label
            class="cursor-pointer flex flex-1 gap-3 items-center min-w-0"
            :for="`binding-user-${u.username}`">
            <span class="avatar" :data-role="u.role" aria-hidden="true">
              {{ (u.displayName || u.username).slice(0, 1).toUpperCase() }}
            </span>
            <span class="flex flex-col min-w-0">
              <span class="flex flex-wrap gap-x-2 items-center min-w-0">
                <span
                  class="font-medium max-w-full text-ink text-sm truncate"
                  >{{ u.displayName || u.username }}</span
                >
                <StatusPill
                  v-if="u.role > 1"
                  class="shrink-0"
                  :label="roleName(u.role) ?? ''"
                  :tone="u.role === 3 ? 'danger' : 'accent'" />
              </span>
              <span class="text-ink-faint text-xs truncate">
                <span class="font-code">{{ u.username }}</span> · {{ u.email }}
              </span>
            </span>
          </label>
          <Transition name="fade">
            <span
              v-if="moved.has(u.username)"
              class="hidden shrink-0 sm:inline text-ink-muted text-xs">
              {{ isBound(u) ? t("binding.boundNow") : t("binding.unboundNow") }}
            </span>
          </Transition>
          <SwapButton
            class="shrink-0"
            size="small"
            variant="outlined"
            :disabled="bulkBusy || loading"
            :icon="
              moved.has(u.username)
                ? 'pi pi-undo'
                : isBound(u)
                  ? 'pi pi-times'
                  : 'pi pi-link'
            "
            :aria-describedby="`binding-user-${u.username}`"
            :label="
              moved.has(u.username)
                ? t('binding.undo')
                : isBound(u)
                  ? t('binding.unbind')
                  : t('binding.bind')
            "
            :loading="pending.has(u.username)"
            :severity="
              !moved.has(u.username) && !isBound(u) ? undefined : 'secondary'
            "
            @click="toggle(u)" />
        </li>
      </ul>
      <Paginator
        v-if="counts[tab] > 10 || first > 0"
        v-model:first="first"
        v-model:rows="rows"
        class="border-hairline border-t"
        current-page-report-template="{currentPage} / {totalPages}"
        template="PrevPageLink CurrentPageReport NextPageLink RowsPerPageDropdown"
        :rows-per-page-options="[10, 20, 50]"
        :total-records="Math.max(counts[tab], first + 1)" />
    </template>
    <p class="sr-only" aria-live="polite">{{ announcement }}</p>
  </section>
</template>

<style scoped>
.bulk {
  display: flex;
  gap: 0.75rem;
  align-items: center;
  min-height: 3.25rem;
  padding: 0.375rem 1.25rem;
  border-block: 1px solid var(--hairline);
  color: var(--ink-muted);
  transition:
    color var(--dur) var(--ease-out),
    background-color var(--dur) var(--ease-out);
}
.bulk[data-active] {
  color: var(--ink);
  background: var(--accent-soft);
}
.usr-list {
  transition: opacity var(--dur-fast) ease;
}
.usr-list[aria-busy="true"] {
  opacity: 0.6;
}
.usr-row {
  display: flex;
  gap: 0.75rem;
  align-items: center;
  min-height: 3.75rem;
  padding: 0.5rem 1.25rem;
  transition: background-color var(--dur) var(--ease-out);
}
.usr-row + .usr-row {
  border-top: 1px solid var(--hairline);
}
.usr-row:hover {
  background: var(--well);
}
.usr-row[data-selected] {
  background: var(--accent-soft);
}
.avatar {
  display: grid;
  place-items: center;
  flex-shrink: 0;
  width: 2rem;
  height: 2rem;
  border-radius: 999px;
  font-size: 0.8125rem;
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
</style>
